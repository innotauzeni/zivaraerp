# eLearning – Angular front end

Angular 21 (standalone components, signals, zoneless) for the Spring Boot API in the parent folder.

## Run locally

```bash
npm install
npm start -- --port 4300      # http://localhost:4300 (4200 is busy on this machine)
```

The dev server proxies `/api/*` and `/files/*` to the API on `http://localhost:8082` (`proxy.conf.json`), so no CORS setup is needed in development.

## Build

```bash
npm run build                 # dist/frontend/browser
```

In production serve `dist/frontend/browser` behind a reverse proxy that forwards `/api` (stripping the prefix) and `/files` to the API, and falls back to `index.html` for unknown paths. If the front end is on another origin, set `APP_CORS_ORIGINS` on the API instead.

## Structure

| Folder | What lives there |
| --- | --- |
| `src/styles.scss` | Design system: light/dark tokens, buttons, cards, tables, forms, badges |
| `core/` | Auth (JWT + refresh rotation), HTTP interceptor (token, refresh, error toasts), guards, theme, toasts, cart state |
| `data/` | One typed client per API area – every endpoint is defined once |
| `shared/` | Reusable UI: icon, stat card, bar chart, course card, modal, empty state, curriculum list, lesson viewer, pipes |
| `layout/` | Shell: sidebar built from `GET /menus/me`, top bar with theme toggle, cart, user menu |
| `features/` | Pages, lazy-loaded per route |

Routes match the menu `slugname`s served by the API, and each route is guarded by the same permission as its menu item.
One page serves several routes where the API scopes the data (orders: purchases vs. admin; coupons: instructor vs. admin).

## Icons

Icons are inline SVG copied from [Lucide](https://lucide.dev) (ISC). `npm run icons` (also run before `start`/`build`) scans the
source for icon names and regenerates `src/app/shared/icons.ts`. Menu icons stored in the database are listed in `EXTRA`
inside `scripts/build-icons.mjs` – add a name there when you create a menu item with a new icon.
