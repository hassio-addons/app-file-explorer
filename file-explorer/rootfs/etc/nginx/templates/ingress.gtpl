server {
    listen {{ .interface }}:{{ .port }} default_server;

    include /etc/nginx/includes/server_params.conf;

    # Home Assistant compresses for the browser, and would unpack this first.
    gzip off;

    # File Browser builds its URLs from the site root, which is the wrong place
    # when Home Assistant hands it out from an Ingress path instead. That path
    # is only known per request, so it is written into the page on the way
    # past.
    #
    # This is two values in the page File Browser serves, not a rewrite of the
    # application: every asset the page loads sits below "/public/static", and
    # "baseURL" in the small block of JSON it bootstraps from is what the
    # router, the API calls and the event stream are all resolved against. The
    # megabytes of JavaScript behind them are never touched.
    sub_filter_once off;
    sub_filter '"/public/static/' '"$ingress_prefix/public/static/';
    sub_filter '"baseURL":"/"' '"baseURL":"$ingress_prefix/"';

    # A small script goes into the page as well, for the two things an Ingress
    # panel needs that a plain browser tab does not; it explains itself. It is
    # served from below, as a file of its own, because File Browser's content
    # security policy admits scripts from its own origin and from nowhere
    # else, and an inline one would need the nonce it mints per page.
    sub_filter '</head>' '<script src="$ingress_prefix/ingress.js"></script></head>';

    location = /ingress.js {
        allow   172.30.32.2;
        deny    all;

        alias /usr/share/filebrowser/ingress.js;
        default_type application/javascript;
    }

    location / {
        allow   172.30.32.2;
        deny    all;

        # In here rather than above, since NGINX forgets about every header set
        # above as soon as a location sets one of its own.
        include /etc/nginx/includes/proxy_params.conf;
        proxy_set_header X-Forwarded-Host $http_host;

        # The address of Home Assistant is shared with every other app that
        # has a panel, so the session is kept to the path of this one.
        proxy_cookie_path / $ingress_prefix/;

        {{ if .auto_login }}
        # Home Assistant has already established who is asking by the time a
        # request reaches Ingress, so File Browser is told to accept that, and
        # each person gets an account of their own. The name is worked out from
        # the Home Assistant user by the maps in upstream.conf.
        #
        # The header is private to this app. Setting it here replaces any copy
        # that arrived with the request, so nothing a browser sends can land
        # in it, and the direct server blanks it the same way.
        proxy_set_header X-Ingress-User $file_explorer_ingress_user;
        {{ else }}
        proxy_set_header X-Ingress-User "";
        {{ end }}

        proxy_pass http://backend;
    }
}
