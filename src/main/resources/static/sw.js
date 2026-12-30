// Solo navegaciones completas. HTMX, formularios y archivos siguen su flujo normal.
// El aviso está dentro del worker para no guardar páginas de usuarios en Cache Storage.
self.addEventListener('fetch', event => {
    const {request} = event;
    if (request.method !== 'GET' || request.mode !== 'navigate' || request.destination !== 'document') return;
    if (new URL(request.url).origin !== self.location.origin) return;

    event.respondWith(fetch(request).catch(() => new Response(`<!doctype html>
        <html lang="es">
        <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Sin conexión — Nexa</title>
            <style>
                body { margin: 0; min-height: 100dvh; display: grid; place-items: center;
                       font: 1rem/1.5 system-ui, sans-serif; color: #1e293b; background: #f8fafc; }
                main { max-width: 24rem; padding: 1.5rem; }
                strong { color: #2d5a87; }
                h1 { font-size: 1.5rem; }
                a { display: inline-block; padding: .75rem 1rem; border-radius: .75rem;
                    background: #2d5a87; color: white; text-decoration: none; }
            </style>
        </head>
        <body>
            <main>
                <strong>Nexa</strong>
                <h1>No se pudo conectar con el portal</h1>
                <p>Revisa tu conexión a internet y vuelve a intentarlo.</p>
                <a href="">Reintentar</a>
            </main>
        </body>
        </html>`, {
        status: 503,
        headers: {'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store'}
    })));
});
