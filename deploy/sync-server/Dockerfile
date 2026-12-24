FROM node:22-alpine
RUN mkdir /data && chown node:node /data
COPY server.mjs /app/server.mjs
USER node
ENV DATA_DIR=/data
VOLUME /data
EXPOSE 8080
CMD ["node", "/app/server.mjs"]
