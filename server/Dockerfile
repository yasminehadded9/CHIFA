# API CHIFAA (Node.js 22)
FROM node:22-alpine

WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force
COPY src ./src
COPY db ./db
COPY openapi.yaml ./

# Dossier des secrets (volume Docker) : appartient à l'utilisateur non privilégié « node »
RUN mkdir -p /run/chifaa-secrets && chown node:node /run/chifaa-secrets
USER node

ENV NODE_ENV=production \
    SECRETS_DIR=/run/chifaa-secrets \
    PORT=8443
EXPOSE 8443

HEALTHCHECK --interval=15s --timeout=5s --retries=5 \
  CMD node -e "require('https').get({host:'localhost',port:8443,path:'/health',rejectUnauthorized:false},r=>process.exit(r.statusCode===200?0:1)).on('error',()=>process.exit(1))"

CMD ["node", "src/server.js"]
