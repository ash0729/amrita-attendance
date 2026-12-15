#!/usr/bin/env python3
# Local stand-in for https://aumscb.amrita.edu used by test/aums-*.e2e.mjs. Stdlib only.
# Usage: python3 -I test/mock-aums.py PORT   (binds 127.0.0.1)
import http.server
import os
import re
import sys
import threading
import time
import json
import mimetypes
from urllib.parse import urlsplit, unquote, parse_qs

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FIX = os.path.join(ROOT, 'test', 'fixtures', 'aums')
STATE = {'expired': False, 'access': [], 'hits': {}, 'modes': {}}
# Optional page behaviours, switched with /__mode?domain=1&grow=1 (cleared by /__restore):
#   domain  the top page, the AUMS JSP frames and the Sakai portal run document.domain = document.domain, the live split
#           (the Sakai container /index.jsp does not, so it cannot read its own live portal child)
#   delay=MS  every /portal* response waits MS first (a Sakai frame that is still loading)
#   grow    every document that hosts an iframe sizes it to the child's scrollHeight on a timer, as AUMS's page script
#           does, and the portal document is 20px taller than its viewport (Sakai's min-height:100vh pagebody)
DOMAIN_JS = '<script>try{document.domain=document.domain}catch(e){}</script>'
GROW_JS = ('<script>setInterval(function(){document.querySelectorAll("iframe").forEach(function(f){'
           'try{var d=f.contentDocument;if(d&&d.documentElement)f.style.height=d.documentElement.scrollHeight+"px"}catch(e){}})},150)</script>')
GROW_CSS = '<style>#content{min-height:100vh}#content:after{content:"";display:block;height:20px}</style>'


def inject_html(path, data):
    modes = STATE['modes']
    add = ''
    if modes.get('domain') == '1' and (path.startswith('/portal') or path.startswith('/aums/Jsp/')) and path != '/index.jsp':
        add += DOMAIN_JS
    if modes.get('grow') == '1':
        if path.startswith('/portal'):
            add += GROW_CSS
        else:
            add += GROW_JS
    if not add:
        return data
    text = data.decode('utf-8')
    m = re.search(r'<head[^>]*>', text, re.I)
    return (text[:m.end()] + add + text[m.end():]).encode('utf-8') if m else text.encode('utf-8')
LOCK = threading.Lock()


def slug(value):
    return re.sub(r'[^A-Za-z0-9]+', '-', value).strip('-')


def resolve(path):
    """Map a URL path to a fixture file: exact file, dir/index.html, or extensionless -> .html."""
    base = os.path.normpath(os.path.join(FIX, path.lstrip('/')))
    if base != FIX and not base.startswith(FIX + os.sep):
        return None
    if os.path.isfile(base):
        return base
    if os.path.isdir(base) and os.path.isfile(os.path.join(base, 'index.html')):
        return os.path.join(base, 'index.html')
    if os.path.isfile(base + '.html'):
        return base + '.html'
    return None


class Handler(http.server.BaseHTTPRequestHandler):
    server_version = 'mock-aums'

    def log_message(self, *args):
        pass

    def send_body(self, code, body, ctype='text/html; charset=utf-8', headers=None):
        data = body if isinstance(body, bytes) else body.encode('utf-8')
        self.send_response(code)
        self.send_header('Content-Type', ctype)
        self.send_header('Content-Length', str(len(data)))
        self.send_header('Cache-Control', 'no-store')
        # Without this Chromium ignores the document.domain setter, and the live frame split cannot be reproduced.
        self.send_header('Origin-Agent-Cluster', '?0')
        for k, v in (headers or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(data)

    def serve_file(self, f, headers=None):
        ctype = mimetypes.guess_type(f)[0] or 'text/html'
        if f.endswith(('.jsp', '.html')) or ctype == 'application/octet-stream':
            ctype = 'text/html; charset=utf-8'
        with open(f, 'rb') as fh:
            data = fh.read()
        if ctype.startswith('text/html') and not f.startswith(os.path.join(FIX, 'access')):
            with LOCK:
                data = inject_html(urlsplit(self.path).path, data)
        self.send_body(200, data, ctype, headers)

    def route(self, method, form):
        parts = urlsplit(self.path)
        path = unquote(parts.path)
        if method == 'GET' and path == '/__assets/course-lookup.json':
            return self.serve_file(os.path.join(ROOT, 'catalog', 'course-lookup.json'))
        if method == 'GET' and path == '/__assets/course-title-choices.json':
            with open(os.path.join(ROOT, 'catalog', 'conflicts.json'), encoding='utf-8') as fh:
                conflicts = json.load(fh)
            choices = {code: [entry['title'] for entry in entries] for code, entries in conflicts.items()}
            return self.send_body(200, json.dumps(choices), 'application/json')
        if method == 'GET' and path == '/__ping':
            return self.send_body(200, 'ok', 'text/plain')
        if path == '/__mode':
            q = parse_qs(parts.query)
            with LOCK:
                STATE['modes'] = {k: v[0] for k, v in q.items() if v}
            return self.send_body(200, json.dumps(STATE['modes']), 'application/json')
        if path == '/__hits':
            with LOCK:
                if 'reset' in parse_qs(parts.query):
                    STATE['hits'] = {}
                return self.send_body(200, json.dumps(STATE['hits']), 'application/json')
        if not path.startswith('/__'):
            with LOCK:
                STATE['hits'][path] = STATE['hits'].get(path, 0) + 1
                delay = int(STATE['modes'].get('delay') or 0) if path.startswith('/portal') else 0
            if delay:
                time.sleep(delay / 1000.0)
        if path == '/__expire':
            with LOCK:
                STATE['expired'] = True
            return self.send_body(200, 'expired', 'text/plain')
        if path == '/__restore':
            with LOCK:
                STATE['expired'] = False
                STATE['modes'] = {}
            return self.send_body(200, 'restored', 'text/plain')
        if path == '/__log':
            with LOCK:
                return self.send_body(200, json.dumps(STATE['access']), 'application/json')
        if path.startswith('/portal') and STATE['expired']:
            self.send_response(302)
            self.send_header('Location', '/cas/login?service=x')
            self.send_header('Content-Length', '0')
            self.end_headers()
            return
        f = resolve(path)
        if path.startswith('/access/content/'):
            with LOCK:
                STATE['access'].append(path)
            if not f:
                return self.send_body(404, 'not found', 'text/plain')
            name = os.path.basename(path)
            return self.serve_file(f, {'Content-Disposition': 'attachment; filename="%s"' % name})
        if f is None:
            return self.send_body(404, 'not found', 'text/plain')
        if method == 'POST':
            # Like AUMS: a semester is answered only when the picker's formSubmit(...) action is posted with it.
            if 'htmlPageTopContainer_selectStep' in form and form.get('htmlPageTopContainer_action', [''])[0].endswith('_SCREEN'):
                step = form['htmlPageTopContainer_selectStep'][0]
                cand = os.path.splitext(f)[0] + '-' + step + '.html'
                if os.path.isfile(cand):
                    f = cand
            if 'collectionId' in form:
                cid = form['collectionId'][0]
                cand = os.path.join(os.path.dirname(f), 'index-' + slug(cid) + '.html')
                if not os.path.isfile(cand):
                    return self.send_body(404, 'no fixture for collection ' + cid, 'text/plain')
                f = cand
        return self.serve_file(f)

    def do_GET(self):
        self.route('GET', {})

    def do_POST(self):
        length = int(self.headers.get('Content-Length') or 0)
        body = self.rfile.read(length).decode('utf-8', 'replace') if length else ''
        self.route('POST', parse_qs(body, keep_blank_values=True))


def main():
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 8766
    server = http.server.ThreadingHTTPServer(('127.0.0.1', port), Handler)
    server.serve_forever()


if __name__ == '__main__':
    main()
