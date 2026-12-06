#!/usr/bin/env python3
# Local stand-in for https://aumscb.amrita.edu used by test/aums-*.e2e.mjs. Stdlib only.
# Usage: python3 -I test/mock-aums.py PORT   (binds 127.0.0.1)
import http.server
import os
import re
import sys
import threading
import json
import mimetypes
from urllib.parse import urlsplit, unquote, parse_qs

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
FIX = os.path.join(ROOT, 'test', 'fixtures', 'aums')
STATE = {'expired': False, 'access': []}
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
        if path == '/__expire':
            with LOCK:
                STATE['expired'] = True
            return self.send_body(200, 'expired', 'text/plain')
        if path == '/__restore':
            with LOCK:
                STATE['expired'] = False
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
            if 'htmlPageTopContainer_selectStep' in form:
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
