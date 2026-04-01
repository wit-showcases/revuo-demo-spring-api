# Revuo Demo — Spring Boot Product Catalog API

A demo e-commerce product catalog API built with Spring Boot 3.2, used to showcase [Revuo](https://revuo.dev) AI code review capabilities.

## Tech Stack

- Java 17
- Spring Boot 3.2
- Spring Data JPA + H2 (in-memory)
- Spring Security
- Lombok
- Bean Validation

## Running Locally

```bash
./mvnw spring-boot:run
```

The API starts on `http://localhost:8080`.

## Endpoints

| Method | Path | Description |
|--------|------|-------------|
| GET | `/health` | Health check |
| GET | `/api/products` | List products |
| POST | `/api/products` | Create product |
| GET | `/api/products/{id}` | Get product |
| GET | `/api/products/search?name=...` | Search products |
| GET | `/api/orders` | List orders |
| POST | `/api/orders` | Create order |
| GET | `/api/admin/users` | List users (admin) |
| GET | `/api/admin/reports` | Generate report (admin) |
