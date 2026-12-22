#!/usr/bin/env bash
#
# Downloads the runtime JARs required by the Kafka integration into this lib/
# folder. The JARs are intentionally NOT committed to git (see .gitignore);
# run this once after cloning, then build/run the project.
#
# Usage:  ./download-deps.sh
#
set -euo pipefail
cd "$(dirname "$0")"

BASE="https://repo1.maven.org/maven2"

# path (under Maven Central) of each required JAR
JARS=(
  "org/apache/kafka/kafka-clients/3.9.0/kafka-clients-3.9.0.jar"
  "org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar"
  "org/slf4j/slf4j-simple/1.7.36/slf4j-simple-1.7.36.jar"
  "com/mysql/mysql-connector-j/8.0.33/mysql-connector-j-8.0.33.jar"
)

for path in "${JARS[@]}"; do
  name="$(basename "$path")"
  if [ -f "$name" ]; then
    echo "exists:      $name"
    continue
  fi
  echo "downloading: $name"
  curl -fSL "$BASE/$path" -o "$name"
done

echo "Done. Dependency JARs are in: $(pwd)"
