# DefectFlow frontend

React + TypeScript + Vite SPA. In development it proxies `/api` to the Spring Boot server at `http://localhost:8080`. Authentication uses session cookies (`withCredentials`) and CSRF (`XSRF-TOKEN` / `X-XSRF-TOKEN`), not localStorage.

## Setup

```bash
cd frontend
npm install
npm run dev
```

Default API base is `/api` (Vite proxy). Optional: copy `.env.example` to `.env` and set `VITE_API_BASE_URL` if the frontend should call the backend without the proxy.

Scripts:

- `npm run dev` — local development (port 5173)
- `npm run build` — production build (`tsc -b && vite build`)
- `npm run preview` — preview the production build
- `npm run lint` — oxlint

The backend must be running for login and data. Create an account on `/register`, or use the bootstrap ADMIN from `backend/.env.local` (`APP_ADMIN_*`). Do not commit secrets.

## Screens

API-backed: Dashboard, Projects (via dashboard; `/projects` redirects), Bugs and comments/history, Test Cases and steps, Test Suites, Test Runs and execution, Releases (quality overview and quality gates), Reports, Users (ADMIN), Invitations.

There is no temporary in-memory data path for those MVP screens.
