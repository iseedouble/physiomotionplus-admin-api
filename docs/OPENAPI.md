# Admin API Swagger

From this repository, start the service with its normal dev Firebase and Google Cloud configuration, then enable API documentation for that local process.

```powershell
$env:API_DOCS_ENABLED = 'true'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
```

| View | Default local URL |
| --- | --- |
| Swagger UI | [Open Swagger UI](http://localhost:8081/swagger-ui/index.html) |
| OpenAPI JSON | [Open JSON](http://localhost:8081/v3/api-docs) |
| OpenAPI YAML | [Open YAML](http://localhost:8081/v3/api-docs.yaml) |

Swagger builds the specification from the Spring controllers. Use **Authorize** with a Firebase ID token from the physio/admin Firebase project for the chosen environment. The API continues to enforce roles and access. Some dynamic response payloads are rendered as generic objects until the controllers return typed response records.

Content publishing, directory management, connection decisions, and private conversations use the admin token. The diagnostic route is included for existing smoke checks.

Documentation is disabled by default. The example binds the listener to localhost. See [Springdoc](https://springdoc.org/) for configuration details.
