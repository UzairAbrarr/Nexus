# run.sh – macOS/Linux start script

## Logic
Same as `run.bat`: `cd "$(dirname "$0")"`, `mvn -q -DskipTests package`, then `java -ea -jar target/nexus.jar "$@"`.
