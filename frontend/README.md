# StockPro React dashboard

Follow the [project setup](../README.md) to start PostgreSQL, Keycloak and WildFly. Run `npm ci` here on a new checkout. Maven invokes `npm run build` during packaging. Deploy the WAR and open the configured application URL with a trailing slash. No separate frontend server is required.

## Session flow

1. React calls the relative `api/v1/me` endpoint. A 401 shows the sign-in page. A 403 prompts the user to contact an administrator.
2. The sign-in link goes to the protected `login` servlet. WildFly handles the authorization code exchange with Keycloak and redirects to React.
3. The dashboard loads `api/v1/me/dashboard` using the HTTP-only session cookie. The EJB resolves the account and scope from the authenticated principal. The first role in AccessService priority order determines the overview when multiple roles are present.
4. Sign-out obtains a CSRF token, posts to the logout servlet and opens Keycloak's sign-out confirmation.

No credentials or tokens are stored by React. Keep secrets out of client-side environment variables. Deployment origins are configured outside the bundle.

## Data available today

- Administrators see linked user, client and warehouse counts.
- Warehouse managers see assigned warehouses and their zone and location counts. Operators see their own warehouse assignments.
- Clients see their own organization, active article count, physical units and reserved units.
- Buyers, customs agents and accountants see role-specific responsibilities and account access. Their business services are still pending.

## Frontend development

With the WAR running, use `npm run dev` for hot reload. Vite reads `STOCKPRO_APP_URL` in its server configuration and proxies session and API requests under the same context path. Use the same hostname as WildFly. Keycloak returns to the registered WildFly callback. After login, reload the Vite tab to use the shared session. Use `npm run lint` to check the frontend.

From the repository root, run `python3 infra/keycloak/check-login.py` against the deployed WAR for all seven roles.
