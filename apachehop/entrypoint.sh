#!/bin/bash

# On lève une erreur si les variables obligatoires ne sont pas définies
: "${POSTGRES_DB_NAME:?}"
: "${POSTGRES_DB_USERNAME:?}"
: "${POSTGRES_DB_PASSWORD:?}"
: "${POSTGRES_DB_HOSTNAME:?}"
: "${POSTGRES_DB_PORT:?}"
: "${CLIENT_SECRET_APACHE_HOP}"

HOP_SIG_DBNAME="${APACHE_HOP_SIG_DBNAME:-${SIG_DBNAME:-}}"

if [ -n "${SIG_DATABASE_VENDOR:-}" ]; then
  case "${SIG_DATABASE_VENDOR,,}" in
    oracle|postgres) ;;
    *)
      echo "SIG_DATABASE_VENDOR doit être 'oracle' ou 'postgres' (valeur reçue: '${SIG_DATABASE_VENDOR}')."
      exit 1
      ;;
  esac

  : "${SIG_HOSTNAME:?}"
  : "${SIG_USERNAME:?}"
  : "${SIG_PASSWORD:?}"
  : "${SIG_PORT_NUMBER:?}"

  if [ -n "${SIG_DRIVER_TYPE:-}" ]; then
    case "${SIG_DRIVER_TYPE,,}" in
      thin|oci) ;;
      *)
        echo "SIG_DRIVER_TYPE doit être 'thin' ou 'oci' (valeur reçue: '${SIG_DRIVER_TYPE}')."
        exit 1
        ;;
    esac
  fi

  if [ "${SIG_DATABASE_VENDOR,,}" = "oracle" ] && [ -z "${APACHE_HOP_SIG_DBNAME:-}" ] && [ -n "${SIG_SERVICE_NAME:-}" ]; then
    HOP_SIG_DBNAME="/${SIG_SERVICE_NAME}"
  fi

  : "${HOP_SIG_DBNAME:?}"
fi

if [ "${SIG_DATABASE_VENDOR,,}" = "oracle" ]; then
  if ! find /opt/hop/lib/jdbc /opt/hop/plugins/databases/oracle /opt/hop/plugins/databases/oraclerdb -maxdepth 1 -type f -iname 'ojdbc*.jar' | grep -q .; then
    echo "Driver JDBC Oracle introuvable (ojdbc*.jar) alors qu'il doit être embarqué dans l'image Apache Hop (ojdbc17 ${OJDBC_VERSION:-23.26.2.0.0})."
    exit 1
  fi
fi

# Utilise jq pour remplacer les variables avec échappement JSON automatique
# Les caractères spéciaux (", &, /, etc.) sont gérés correctement
jq \
  --arg db_name "$POSTGRES_DB_NAME" \
  --arg db_username "$POSTGRES_DB_USERNAME" \
  --arg db_password "$POSTGRES_DB_PASSWORD" \
  --arg db_hostname "$POSTGRES_DB_HOSTNAME" \
  --arg db_port "$POSTGRES_DB_PORT" \
  --arg sig_hostname "${SIG_HOSTNAME}" \
  --arg sig_vendor "${SIG_DATABASE_VENDOR}" \
  --arg sig_dbname "${HOP_SIG_DBNAME}" \
  --arg sig_username "${SIG_USERNAME}" \
  --arg sig_password "${SIG_PASSWORD}" \
  --arg sig_port "${SIG_PORT_NUMBER}" \
  --arg client_secret "$CLIENT_SECRET_APACHE_HOP" \
  '.variables[0].value = $db_name |
   .variables[1].value = $db_username |
   .variables[2].value = $db_password |
   .variables[3].value = $db_hostname |
   .variables[4].value = $db_port |
   .variables[5].value = $sig_hostname |
   .variables[6].value = $sig_vendor |
   .variables[7].value = $sig_dbname |
   .variables[8].value = $sig_username |
   .variables[9].value = $sig_password |
   .variables[10].value = $sig_port |
   .variables[11].value = $client_secret' \
  /opt/hop/variables.json > /tmp/variables.json

# On s'assure que le fichier est dans la liste, même si la variable est définie au runtime
export HOP_ENVIRONMENT_CONFIG_FILE_NAME_PATHS="/tmp/variables.json,${HOP_ENVIRONMENT_CONFIG_FILE_NAME_PATHS}"

case "$1" in
  hop )
    exec /opt/hop/run.sh "${@:1}"
    ;;
  * )
    exec "$@"
    ;;
esac