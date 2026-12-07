FROM apache/hop:2.16.0

# Installer en tant que root
USER root

# Installe jq pour le script d'entrypoint
## TODO: cibler plus précisément les répertoires dans lesquels HOP va écrire
RUN apk add --no-cache jq=1.8.2-r0 && \
    find /opt/hop -type d -exec chmod a=rwxt {} + && \
    mkdir -p /opt/hop/lib/jdbc

# Même version que REMOcRA
ARG OJDBC_VERSION=23.26.2.0.0
ARG OJDBC_ARTIFACT=ojdbc17
ARG OJDBC_JAR=ojdbc17-23.26.2.0.0.jar
ADD --checksum=sha256:96010f27fce64c285f9d1aab8f96357b8e00c49c9ad041ecf140c9d7d27eb3fb \
    "https://repo1.maven.org/maven2/com/oracle/database/jdbc/${OJDBC_ARTIFACT}/${OJDBC_VERSION}/${OJDBC_JAR}" \
    /opt/hop/plugins/databases/oracle/
RUN mkdir -p /opt/hop/plugins/databases/oraclerdb /opt/hop/lib/jdbc && \
    cp -f "/opt/hop/plugins/databases/oracle/${OJDBC_JAR}" "/opt/hop/plugins/databases/oraclerdb/${OJDBC_JAR}" && \
    cp -f "/opt/hop/plugins/databases/oracle/${OJDBC_JAR}" "/opt/hop/lib/jdbc/${OJDBC_JAR}" && \
    chown hop:hop "/opt/hop/plugins/databases/oracle/${OJDBC_JAR}" "/opt/hop/plugins/databases/oraclerdb/${OJDBC_JAR}" "/opt/hop/lib/jdbc/${OJDBC_JAR}" && \
    chmod 0644 "/opt/hop/plugins/databases/oracle/${OJDBC_JAR}" "/opt/hop/plugins/databases/oraclerdb/${OJDBC_JAR}" "/opt/hop/lib/jdbc/${OJDBC_JAR}"

# Copier le fichier variables.json template
COPY variables.json /opt/hop/variables.json

COPY remocra.json /files/metadata/rdbms/remocra.json
COPY sig_postgres.json /files/metadata/rdbms/sig_postgres.json
COPY sig_oracle.json /files/metadata/rdbms/sig_oracle.json

COPY local.json /files/metadata/pipeline-run-configuration/local.json

RUN mkdir -p /files/tasks

# Copier l'entrypoint personnalisé et le rendre exécutable
COPY --chmod=a+x entrypoint.sh /entrypoint.sh

# Changer d'utilisateur en dernier
USER hop

ENV HOP_SERVER_PORT=8060

ENV HOP_PROJECT_FOLDER=/files/tasks
ENV HOP_SERVER_METADATA_FOLDER=/files/metadata

ENTRYPOINT [ "/entrypoint.sh" ]
CMD ["hop"]
