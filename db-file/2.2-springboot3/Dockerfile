ARG MYSQL_VERSION=8.0.46
FROM mysql:${MYSQL_VERSION}

MAINTAINER opsli.com
LABEL version=V2.2.0
LABEL description=OPSLI-快速开发平台
LABEL qqGroup=724850675

ENV TZ=Asia/Shanghai

# 切换为上海时区
RUN ln -sf /usr/share/zoneinfo/$TZ /etc/localtime \
    && echo $TZ > /etc/timezone

COPY ./opsli-boot.sql /docker-entrypoint-initdb.d
COPY ./3.1.0-inbox.sql /docker-entrypoint-initdb.d/opsli-inbox.sql
COPY ./3.1.0-notice.sql /docker-entrypoint-initdb.d/opsli-notice.sql
COPY ./generator/3.1.1.sql /docker-entrypoint-initdb.d/opsli-generator-history.sql
COPY ./generator/3.1.2.sql /docker-entrypoint-initdb.d/opsli-generator-preset.sql
COPY ./generator/3.1.3.sql /docker-entrypoint-initdb.d/opsli-generator-plan.sql
COPY ./generator/3.1.4.sql /docker-entrypoint-initdb.d/opsli-generator-inspection.sql
COPY ./generator/3.2.0.sql /docker-entrypoint-initdb.d/opsli-generator-model.sql
COPY ./generator/3.2.1.sql /docker-entrypoint-initdb.d/opsli-generator-tenant-dict.sql
COPY ./generator/3.2.2.sql /docker-entrypoint-initdb.d/opsli-generator-relation.sql
COPY ./generator/ai-global.sql /docker-entrypoint-initdb.d/opsli-generator-global.sql
COPY ./generator/ai-allowlist.sql /docker-entrypoint-initdb.d/opsli-generator-whitelist.sql
