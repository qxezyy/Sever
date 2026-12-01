#!/usr/bin/env bash
set -Eeuo pipefail
PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERSION=3.9.9
MAVEN_DIR="$PROJECT_DIR/.mvn/apache-maven-$VERSION"
if [[ ! -x "$MAVEN_DIR/bin/mvn" ]]; then
  command -v curl >/dev/null 2>&1 || { echo "Нужен curl: sudo apt install curl"; exit 1; }
  mkdir -p "$PROJECT_DIR/.mvn"
  ARCHIVE="$PROJECT_DIR/.mvn/apache-maven-$VERSION-bin.tar.gz"
  URL="https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$VERSION/apache-maven-$VERSION-bin.tar.gz"
  curl --fail --location --retry 2 --connect-timeout 15 "$URL" -o "$ARCHIVE"
  curl --fail --location --retry 2 --connect-timeout 15 "$URL.sha512" -o "$ARCHIVE.sha512"
  EXPECTED="$(tr -d '[:space:]' < "$ARCHIVE.sha512")"
  ACTUAL="$(sha512sum "$ARCHIVE" | cut -d ' ' -f1)"
  [[ "$EXPECTED" == "$ACTUAL" ]] || { echo "Контрольная сумма Maven не совпала"; exit 1; }
  tar -xzf "$ARCHIVE" -C "$PROJECT_DIR/.mvn"
  rm "$ARCHIVE" "$ARCHIVE.sha512"
fi
exec "$MAVEN_DIR/bin/mvn" "$@"
