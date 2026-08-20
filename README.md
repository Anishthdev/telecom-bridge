# Telecom-Bridge Gateway

This repository contains a Java microservice built around a small Diameter codec, an async REST gateway, and a standalone simulator. The objective is to demonstrate a REST-to-Diameter transaction flow consistent with RFC 6733 and RFC 4006.

## Modules

- diameter-core: shared Diameter message model and codec.
- gateway: Spring Boot REST-to-Diameter service.
- simulator: standalone Diameter server emulator.

## Prerequisites

- Java 17+
- Maven 3.9+

## Build

```bash
cd telecom-bridge
./mvnw -q test
```

## Run the Diameter simulator

```bash
cd telecom-bridge
java -jar simulator/target/simulator-1.0.0-SNAPSHOT.jar
```

## Run the REST gateway

```bash
cd telecom-bridge
java -jar gateway/target/gateway-1.0.0-SNAPSHOT.jar --diameter.host=localhost --diameter.port=3868
```

## Example request

```bash
curl -X POST http://localhost:8080/api/v1/charge \
  -H "Content-Type: application/json" \
  -d '{"msisdn":"447700900000","amount":10.50,"currency":"USD"}'
```

## Notes

- The Diameter client maintains a long-lived TCP connection.
- It performs CER/CEA on startup.
- The gateway handles each REST request asynchronously without blocking on the Diameter reply.
- The simulator responds to CCR with a CCA after a 50–100 ms delay.
