# Log4j to Neon Postgres

A minimal example that writes [Apache Log4j](https://logging.apache.org/log4j/2.x/) log events
into a [Neon](https://neon.tech) Postgres table with the Log4j
[JDBC appender](https://logging.apache.org/log4j/2.x/manual/appenders/database.html#JdbcAppender).

Each log event becomes one row:

| Column       | Type          | Source                    |
|--------------|---------------|---------------------------|
| `event_time` | `TIMESTAMPTZ` | event timestamp           |
| `level`      | `TEXT`        | `%level`                  |
| `logger`     | `TEXT`        | `%logger`                 |
| `thread`     | `TEXT`        | `%thread`                 |
| `message`    | `TEXT`        | `%message`                |
| `exception`  | `TEXT`        | `%ex{full}`, empty if none |

## Requirements

- Java 17 or later
- Maven 3.9 or later
- A Neon project (the Free plan is enough)

## 1. Create the table

Open the SQL Editor of your Neon project and run [`schema.sql`](schema.sql),
or run it with `psql`:

```shell
psql "postgresql://<user>:<password>@<endpoint>.neon.tech/neondb?sslmode=require" -f schema.sql
```

## 2. Set the connection details

Take the host, database, user and password from **Connect** in the Neon console.
They are read from environment variables, so no credentials are stored in the repository.

```shell
export NEON_JDBC_URL="jdbc:postgresql://<endpoint>.neon.tech/neondb?sslmode=require"
export NEON_USER="<user>"
export NEON_PASSWORD="<password>"
```

## 3. Run

```shell
mvn compile exec:java
```

The application logs four events, one of them with an exception.

## 4. Query the logs

```sql
SELECT event_time, level, logger, message
FROM logs
ORDER BY event_time DESC
LIMIT 20;
```

```text
         event_time         | level |   logger    |              message
----------------------------+-------+-------------+------------------------------------
 2026-12-17 06:39:20.747+00 | INFO  | example.App | Application finished
 2026-12-17 06:39:19.948+00 | ERROR | example.App | Could not parse the order quantity
 2026-12-17 06:39:19.187+00 | WARN  | example.App | Disk usage at 91 percent
 2026-12-17 06:39:15.682+00 | INFO  | example.App | Application started
```

Only the events that carry a stack trace:

```sql
SELECT event_time, message, exception
FROM logs
WHERE exception <> ''
ORDER BY event_time DESC;
```

## How it works

The whole integration is the `JDBC` appender in
[`src/main/resources/log4j2.xml`](src/main/resources/log4j2.xml):

```xml
<JDBC name="NEON" tableName="logs">
  <PoolingDriver connectionString="${env:NEON_JDBC_URL}"
                 userName="${env:NEON_USER}"
                 password="${env:NEON_PASSWORD}"/>
  <ColumnMapping name="event_time" columnType="java.sql.Timestamp"/>
  <ColumnMapping name="level" pattern="%level"/>
  <ColumnMapping name="logger" pattern="%logger"/>
  <ColumnMapping name="thread" pattern="%thread"/>
  <ColumnMapping name="message" pattern="%message"/>
  <ColumnMapping name="exception" pattern="%ex{full}"/>
</JDBC>
```

The application code only uses the Log4j API. Nothing in it knows about the database.

`PoolingDriver` comes from the `log4j-jdbc-dbcp2` module and keeps the database connection
open in a pool, so only the first log event pays for the TLS connection to Neon.
The plain `DriverManager` connection source also works, but it opens a new connection
for every event.

## Tested with

| Component         | Version                         |
|-------------------|---------------------------------|
| Neon Postgres     | PostgreSQL 18.7, pooled endpoint |
| Apache Log4j      | 2.26.1                          |
| PostgreSQL driver | 42.7.14                         |
| Java              | 17                              |

To test it yourself, follow steps 1 to 4 above: after one run the `logs` table holds
four new rows, and the `ERROR` row carries the full stack trace in `exception`.

## Batching and scale-to-zero

Measured from a client in India against a Neon Free plan project in `us-east-2`.

### Pooling and batch inserts

20 log events per run:

| Configuration                      | Per event (median) | 20 events in total | Connections opened |
|------------------------------------|--------------------|--------------------|--------------------|
| `DriverManager`                    | 3152 ms            | 71.5 s             | 20                 |
| `PoolingDriver` (this example)     | 796 ms             | 19.1 s             | 1                  |
| `PoolingDriver`, `bufferSize="20"` | 0 ms               | 3.9 s              | 1                  |

The connections were counted from the PostgreSQL driver's own log.

To write events in batches, add `bufferSize` to the appender:

```xml
<JDBC name="NEON" tableName="logs" bufferSize="20">
```

Log4j then holds up to 20 events in memory and inserts them as one batch,
and flushes what is left when the application shuts down.
Events still in the buffer are lost if the JVM is killed before a flush,
which is why this example leaves batching off.

### Scale-to-zero

One event, 400 seconds without any activity, then two more events:

| Configuration   | Before idle | First event after idle | Second event after idle | Connections opened |
|-----------------|-------------|------------------------|-------------------------|--------------------|
| `PoolingDriver` | 3329 ms     | 4837 ms                | 762 ms                  | 2                  |
| `DriverManager` | 3507 ms     | 4968 ms                | 3142 ms                 | 3                  |

No event was lost and no error was logged. The pooled connection did not survive
the idle period, and the pool opened a new one on its own. The first event after
the idle period took about 1.5 s longer than a normal new connection.

## License

[Apache License 2.0](LICENSE)
