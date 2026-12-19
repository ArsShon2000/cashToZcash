# frontend — React 18 + TypeScript (Vite)

Одно приложение, два маршрута:
- `/` — **киоск** (экран банкомата): адрес → купюры → подтверждение → результат;
- `/panel` — **пульт купюр** для демо: кнопки «вставить 1000/2000/5000/10000 ₸», «фальшивка», «замятие».

```
src/
├── kiosk/    экраны киоска, работа с backend (REST + SSE)
├── panel/    пульт, WebSocket к cim-service (ws://<host>:5847/sim)
└── shared/   общие компоненты, типы API, форматирование денег
```

Стек: React Router, Zustand, @yudiel/react-qr-scanner.

## Создание проекта (один раз)

```powershell
npm create vite@latest . -- --template react-ts
npm install react-router-dom zustand @yudiel/react-qr-scanner
```
