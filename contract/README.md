# contract — общие договорённости

Меняются только вместе, через pull request с ревью второго участника.

- `cim/` — JSON-примеры сообщений XFS4IoT CIM между backend и cim-service (command / acknowledge / event / completion). Имена полей сверять с CWA 17852.
- `kiosk-api/` — API киоска: `POST /api/tx`, `GET /api/tx/{id}/events` (SSE), `POST /api/tx/{id}/confirm|cancel`, `GET /api/tx/{id}`, `GET /api/rate`, `GET /api/health`.
