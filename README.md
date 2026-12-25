# StockPro

Warehouse management project for a three-person team. This first setup runs the Jakarta EE core on WildFly in IntelliJ. Compose currently starts only the core database.

## Local development

Use JDK 21, Docker Compose and WildFly 31+ with the full profile. Run commands from the repository root.

1. On a fresh clone, copy `.env.example` to `.env` and replace the password placeholder with a unique local password. Keep an existing `.env` intact. The database initializes credentials only on first volume creation.
2. Run `docker compose up -d --wait postgres`. The database is `stockpro_core` on `127.0.0.1:5433`. Data persists across `docker compose down`.
3. Run `(cd backend && ./mvnw verify)`. Maven builds `target/stockpro.war` and stages the JDBC driver under `target/drivers`. Integration tests start a disposable PostgreSQL 16 container with independent credentials and a random port. Use `./mvnw test` inside backend for unit tests only.

## WildFly in IntelliJ

1. Import `backend/pom.xml` as Maven with JDK 21. Create a local WildFly run configuration using `standalone-full.xml`. Prefer a dedicated server configuration for this project.
2. Set the server environment variables from the root `.env` file in the run configuration. Compose reads that file automatically. WildFly needs the same three values at each startup.
3. Start the server without the WAR for the first run. Set `WILDFLY_HOME` to your WildFly installation directory in the terminal. Run the following once from the repository root against the default management port (9990).

```sh
"$WILDFLY_HOME/bin/jboss-cli.sh" --connect --file=infra/wildfly/postgres.cli
```

The script deploys the JDBC driver and registers `java:jboss/datasources/StockProDS` in the running server configuration. It skips existing resources and tests the pool. Expect a true result. The server resolves credentials from environment variables.

4. Add the WAR to IntelliJ's Deployment tab with context root `/stockpro`. Redeploy and visit [the starter endpoint](http://localhost:8080/stockpro/api/hello-world). The endpoint checks HTTP deployment. The CLI checks database connectivity.

## Hosting and grading

Keep the local Docker database for the offline grading setup. For optional hosted deployment, supply these variables to a separate WildFly environment through the host's secret settings. Keep the local Compose file and local credentials independent.

- `STOCKPRO_DB_URL=jdbc:postgresql://<neon-host>:5432/<database>?sslmode=verify-full`
- `STOCKPRO_DB_USER` and `STOCKPRO_DB_PASSWORD` from the hosted database role

Use a trusted CA certificate for the JDBC connection. Keep credentials out of the URL. Each environment has independent data. Automatic JPA schema creation is disabled. Schema migrations will accompany the domain model.
