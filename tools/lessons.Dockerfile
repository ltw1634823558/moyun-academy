FROM node:22-bookworm-slim AS node
FROM eclipse-temurin:21-jdk-jammy AS jdk
FROM python:3.12-bookworm
COPY --from=node /usr/local/bin/node /usr/local/bin/node
COPY --from=node /usr/local/lib/node_modules/npm /usr/local/lib/node_modules/npm
RUN ln -s /usr/local/lib/node_modules/npm/bin/npm-cli.js /usr/local/bin/npm
RUN pip install --no-cache-dir numpy psutil openpyxl tokenizers pypdf
ENV OPENBLAS_NUM_THREADS=1 HOME=/tmp PYTHONHASHSEED=0
COPY --from=jdk /opt/java/openjdk /opt/java/openjdk
ENV JAVA_HOME=/opt/java/openjdk
ENV PATH=/opt/java/openjdk/bin:$PATH
WORKDIR /tmp
USER 65534
ENTRYPOINT ["python","-B","-u","/review/tools/verify_all.py","--all","--jobs","4"]
