# Pip Studio: web studio + renderer in one container.
FROM node:22-bookworm

RUN apt-get update && apt-get install -y --no-install-recommends \
      ffmpeg espeak-ng python3 python3-pip unzip curl \
      libnss3 libdbus-1-3 libatk1.0-0 libgbm1 libasound2 libxrandr2 libxkbcommon0 \
      libxfixes3 libxcomposite1 libxdamage1 libatk-bridge2.0-0 libpango-1.0-0 libcairo2 libcups2 \
  && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY requirements.txt ./
RUN pip3 install --break-system-packages --no-cache-dir -r requirements.txt

COPY package.json package-lock.json ./
RUN npm ci
# Remotion's own headless Chrome (used when CHROME_PATH isn't set)
RUN npx remotion browser ensure

COPY tools ./tools
RUN bash tools/install-rhubarb.sh

COPY . .
RUN npm run build:web

ENV NODE_ENV=production PORT=8787 DATA_DIR=/data
VOLUME /data
EXPOSE 8787
CMD ["npx", "tsx", "src/server/index.ts"]
