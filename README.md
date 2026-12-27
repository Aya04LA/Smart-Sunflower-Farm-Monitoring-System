# 🌻 Smart Sunflower Farm Monitoring System

A distributed-systems course project: a **simulated** sunflower farm where every sensor service
speaks a different protocol (REST, SOAP, Java RMI, raw TCP), critical readings travel through Kafka
as alerts, and one web dashboard shows it all.

![The dashboard while the soil is too dry: a red banner, the four sensor cards with their trends, and one open alert that says what to do](docs/dashboard.png)

## 🎯 What it does

- Each service takes a simulated reading **every 10 seconds** and stores it in MySQL.
- Values wander around normal. Now and then something goes wrong for a minute or two: dry soil, a heat wave, acid soil or a storm.
- When a sensor becomes critical, its service sends **one** alert to Kafka, and another message when it recovers.
  The alert service saves both, so alerts open and close by themselves.
- The dashboard refreshes every 10 seconds. It shows how old each reading is and says so when a
  sensor goes silent or the database is down.

There is no real hardware: the numbers are generated, and they change faster than on a real farm.

## 🏗️ Architecture

| Service | Technology | Port | Purpose |
|---------|-----------|------|---------|
| Humidity Service | JAX-RS (REST) | 8081 | Soil & air humidity |
| Temperature Service | JAX-WS (SOAP) | 8085 | Air & soil temperature |
| pH Service | Java RMI | 1099 | Soil pH |
| Weather Service | TCP sockets | 9090 | Wind, rain and sunlight |
| Alert Service | Apache Kafka | 9092 (broker) | Saves alerts from the `sunflower-alerts` topic |
| Dashboard | Web app (Jetty) | 8090 | Shows readings, trends and alerts |

```
 clients                services                              storage            browser

 REST ───> Humidity ────┐
 SOAP ───> Temperature ─┤── readings ──────────────────────>  MySQL  ──> Dashboard (:8090)
 RMI ────> pH ──────────┤                                       ^
 TCP ────> Weather ─────┘                                       │
              │                                                 │
              └── critical / recovered ──> Kafka ──> Alert service
```

The dashboard reads the database only; it does not call the services.

### Five ways to communicate, side by side

| | In this project | Good at | Costs |
|---|---|---|---|
| **REST** | JSON over HTTP; errors are status codes (400, 503) | Any client can use it, even a browser | No formal contract: the client has to know the fields |
| **SOAP** | The WSDL describes every operation; errors are SOAP faults | A contract that tools can turn into a client | A lot of XML around a small answer |
| **RMI** | `getCurrentReading()` returns a real Java object | Feels like calling a local method | Java on both sides, with the same classes |
| **TCP** | One text command per line, one line of JSON back | Very little overhead, full control | You build it all yourself: message ends, limits, timeouts |
| **Kafka** | Alerts wait in a topic until the alert service has saved them | Sender and receiver need not run at the same time | A broker to run, and messages can arrive twice |

### What happens when something fails

| Down | Effect |
|---|---|
| MySQL | Clients get an error instead of a false success, and the dashboard shows a banner. Saving resumes without restarts; readings from the gap are not stored. |
| Kafka | Readings continue. The alert is tried again with every new reading while the sensor stays critical. |
| Alert service | Alerts wait in Kafka and are saved when it is back. |
| A sensor service | After 60 seconds its card says "No recent data". |

## ⚙️ Run it

You need JDK 17 or newer, Maven, and Docker (for MySQL and Kafka).

**1. Start MySQL and Kafka**

```bash
docker compose up -d --wait
```

This creates the tables from [`database-setup.sql`](database-setup.sql) on the first start.
If you ran an older version of this project, reset the database first, because the tables have changed.
This deletes the stored readings: `docker compose down -v`.

**2. Build and test**

```bash
mvn package
```

**3. Start the services**, each in its own terminal, from the project folder

```bash
java -jar humidity-service/target/humidity-service.jar
```
```bash
java -jar temperature-service/target/temperature-service.jar
```
```bash
java -jar ph-service/target/ph-service.jar
```
```bash
java -jar weather-service/target/weather-service.jar
```
```bash
java -jar alert-service/target/alert-service.jar
```

**4. Start the dashboard**

```bash
cd dashboard
mvn jetty:run
```

Open <http://localhost:8090>.

**5. Cause an alert** without waiting for one: report very dry soil.

```bash
curl -X POST -H "Content-Type: application/json" -d '{"soilMoisture": 20, "airHumidity": 50}' http://localhost:8081/api/humidity/reading
```

(In Windows PowerShell:
`Invoke-RestMethod -Method Post -ContentType application/json -Body '{"soilMoisture": 20, "airHumidity": 50}' http://localhost:8081/api/humidity/reading`)

The dashboard turns red at its next refresh. The soil recovers over about half a minute, and the alert closes.

<details>
<summary>Without Docker</summary>

Create the tables with `mysql -u root -p < database-setup.sql`, start Kafka, and set the variables
below. Kafka creates the `sunflower-alerts` topic by itself unless that is switched off in its settings.
</details>

### Settings

The defaults match `docker compose`.

| Variable | Default | Used by |
|----------|---------|---------|
| `DB_URL` | `jdbc:mysql://localhost:3307/sunflower_farm` | all services, dashboard |
| `DB_USER` | `root` | all services, dashboard |
| `DB_PASSWORD` | `root` | all services, dashboard, docker compose |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | all services |
| `SENSOR_INTERVAL_SECONDS` | `10` | the four sensor services |

## 🧪 Try each protocol

- **REST**: open <http://localhost:8081/api/humidity/current>
- **SOAP**: `java -cp temperature-service/target/temperature-service.jar com.sunflower.farm.temperature.TemperatureClient`
- **RMI**: `java -cp ph-service/target/ph-service.jar com.sunflower.farm.ph.PhRMIClient`
- **TCP**: `java -cp weather-service/target/weather-service.jar com.sunflower.farm.weather.WeatherInteractiveClient`
- **Kafka**: `java -cp alert-service/target/alert-service.jar com.sunflower.farm.alert.AlertProducer`

`mvn package` also runs the automated tests. They talk to the real REST, RMI and TCP servers, with an
in-memory database instead of MySQL and a mock broker instead of Kafka, so they need no Docker.

## 📊 Sunflower conditions

| | Normal | Critical |
|---|---|---|
| Soil moisture | 60–80% | below 50% or above 85% |
| Air humidity | 40–70% | below 30% or above 80% |
| Air temperature | 20–30°C | below 15°C or above 35°C |
| Soil temperature | 15–25°C | below 10°C or above 30°C |
| Soil pH | 6.0–7.5 | below 5.5 or above 8.0 |
| Wind | under 40 km/h | above 60 km/h |
| Rain | under 50 mm | above 100 mm |
| Sunlight | 6–8 hours | below 4 hours |

Anything in between is a warning.

## 📝 Project structure

```
├── common/               # Shared: database access, alerts, simulated signals
├── humidity-service/     # JAX-RS REST API
├── temperature-service/  # JAX-WS SOAP service
├── ph-service/           # Java RMI service
├── weather-service/      # TCP socket server
├── alert-service/        # Kafka consumer, and a producer for test alerts
└── dashboard/            # Web dashboard
```

## ⚠️ Limits

This is a course project for one computer. All ports accept local connections only, there are no user
accounts, and the default database password is `root`.

## 🎓 Context

Developed for the Distributed Systems course (2025-2026) at ISMAGI Rabat.

**Authors:** [Laajoul Aya](https://www.linkedin.com/in/ayalaajoul/) and Fadil Aboubakar Sidik

This project is for educational purposes.
