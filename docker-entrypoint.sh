#!/bin/sh
set -eu

# Convert cloud provider DATABASE_URL (e.g., Render PostgreSQL postgres://...) into Spring Boot JDBC settings
# whenever DB_URL is not explicitly configured.
if [ -z "${DB_URL:-}" ] && [ -n "${DATABASE_URL:-}" ]; then
  scheme="${DATABASE_URL%%://*}"
  rest="${DATABASE_URL#*://}"
  userinfo=""
  hostpath="$rest"
  case "$rest" in
    *@*)
      userinfo="${rest%%@*}"
      hostpath="${rest#*@}"
      ;;
  esac

  if [ -n "$userinfo" ]; then
    if [ -z "${DB_USERNAME:-}" ]; then
      export DB_USERNAME="${userinfo%%:*}"
    fi
    case "$userinfo" in
      *:*)
        if [ -z "${DB_PASSWORD:-}" ]; then
          export DB_PASSWORD="${userinfo#*:}"
        fi
        ;;
    esac
  fi

  case "$scheme" in
    postgres|postgresql)
      export DB_URL="jdbc:postgresql://${hostpath}"
      ;;
    mysql)
      export DB_URL="jdbc:mysql://${hostpath}"
      ;;
  esac
fi

mkdir -p "${CAREJOURNEY_UPLOAD_DIR:-/app/uploads}"

exec java ${JAVA_OPTS:--XX:+UseContainerSupport -XX:MaxRAMPercentage=70.0 -XX:+UseSerialGC -Djava.security.egd=file:/dev/./urandom} -jar /app/app.jar
