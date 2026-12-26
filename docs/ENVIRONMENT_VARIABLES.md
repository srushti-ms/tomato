# Environment variables

The application reads process environment variables. Values below are placeholders. The .env file is not loaded automatically by Spring Boot.

| Variable | Default | Purpose |
|---|---|---|
| DATABASE_URL | Required | PostgreSQL JDBC URL |
| DATABASE_USERNAME | Required | Database role |
| DATABASE_PASSWORD | Required | Database password |
| REDIS_URL | Required | Redis TCP URL, including TLS scheme where needed |
| PORT | Unset | Hosting platform HTTP port, takes precedence over SERVER_PORT |
| SERVER_PORT | 8080 | Local HTTP port |
| JWT_SECRET | Empty | Required application token configuration |
| JWT_EXPIRATION | 1h | Token lifetime |
| ADMIN_EMAIL | Empty | Optional initial admin email |
| ADMIN_PASSWORD | Empty | Optional initial admin password |
| PAYMENT_WEBHOOK_SECRET | Empty | Mock provider configuration |
| DISPATCH_RADIUS_KM | 25 | Candidate search radius |
| DISPATCH_POLL_MS | 1000 | Worker polling interval |
| DISPATCH_WORKER_ENABLED | true | Enable scheduled dispatch |
| RIDER_STALE_CHECK_MS | 10000 | Stale rider check interval |
| EVALUATION_API_ENABLED | false | Enable evaluator actor creation in a dedicated evaluation environment |
| AI_PROVIDER | gemini | Select gemini or groq |
| GEMINI_API_KEY | Empty | Gemini provider key |
| GEMINI_MODEL | gemini-3.8-flash | Configured Gemini model |
| GEMINI_BASE_URL | https://generativelanguage.googleapis.com | Gemini API origin |
| GEMINI_CONNECT_TIMEOUT_MS | 5000 | Connect timeout |
| GEMINI_RESPONSE_TIMEOUT_MS | 15000 | Response timeout |
| GROQ_API_KEY | Empty | Groq provider key |
| GROQ_MODEL | Empty | Groq model, required when selected |
| GROQ_BASE_URL | https://api.groq.com/openai/v1 | Groq API base URL |
| GROQ_CONNECT_TIMEOUT_MS | 10000 | Connect timeout |
| GROQ_RESPONSE_TIMEOUT_MS | 60000 | Response timeout |

Use your platform's private environment configuration for deployment. Set both admin values together if using the optional seed. Model availability depends on the provider account. The source also supports tracking speed and allowance properties with defaults of 25 km/h, 15 preparation minutes and 5 delivery allowance minutes.