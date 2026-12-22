# Downloads the runtime JARs required by the Kafka integration into this lib/
# folder. The JARs are intentionally NOT committed to git (see .gitignore);
# run this once after cloning, then build/run the project.
#
# Usage:  powershell -ExecutionPolicy Bypass -File .\download-deps.ps1

$ErrorActionPreference = "Stop"
Set-Location $PSScriptRoot

$base = "https://repo1.maven.org/maven2"

# path (under Maven Central) of each required JAR
$jars = @(
  "org/apache/kafka/kafka-clients/3.9.0/kafka-clients-3.9.0.jar",
  "org/slf4j/slf4j-api/1.7.36/slf4j-api-1.7.36.jar",
  "org/slf4j/slf4j-simple/1.7.36/slf4j-simple-1.7.36.jar",
  "com/mysql/mysql-connector-j/8.0.33/mysql-connector-j-8.0.33.jar"
)

foreach ($path in $jars) {
  $name = Split-Path $path -Leaf
  if (Test-Path $name) {
    Write-Host "exists:      $name"
    continue
  }
  Write-Host "downloading: $name"
  Invoke-WebRequest -Uri "$base/$path" -OutFile $name
}

Write-Host "Done. Dependency JARs are in: $PWD"
