# lib/ — third-party JARs

These dependencies are **not committed** to git. Fetch them once after cloning:

```bash
# macOS / Linux / Git Bash
./download-deps.sh
```
```powershell
# Windows PowerShell
powershell -ExecutionPolicy Bypass -File .\download-deps.ps1
```

This downloads the following from Maven Central into this folder:

| JAR | Purpose |
|-----|---------|
| `kafka-clients-3.9.0.jar` | Kafka producer & consumer API |
| `slf4j-api-1.7.36.jar` | Logging facade required by kafka-clients |
| `slf4j-simple-1.7.36.jar` | Simple console logging backend for slf4j |
| `mysql-connector-j-8.0.33.jar` | JDBC driver used by the Audit consumer |

`nbproject/project.properties` references `kafka-clients`, `slf4j-api` and
`slf4j-simple` from this folder on the compile/run classpath. The MySQL driver
is here for running the Audit consumer from the command line.

> Note: the Swing UI also depends on `jcalendar-1.4.jar` and a MySQL connector,
> referenced in `project.properties` by their original download location. Those
> are the project's pre-existing dependencies and are unrelated to Kafka.
