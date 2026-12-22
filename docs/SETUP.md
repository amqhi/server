# Self-hosting Setup

This guide walks you through setting up and running the server.

## Overview

Running the server is straightforward:

1. Set up a PostgreSQL database.
2. Set up an S3-compatible storage solution and create a bucket.
3. Install JRE 25 or later.
4. Configure the server using the provided `.env` file.
5. Download and run the server JAR file.

Once everything is configured, you can run the server as a systemd service.

## Prerequisites

- Java Runtime Environment (JRE) 25 or later
- PostgreSQL
- S3-compatible storage
- Linux with systemd (for the service configuration in this guide)

## 1. Set Up the Database

First, create a database for your ecosystem.

```bash
createdb my-ecosystem
```

Download the database schema:

```bash
curl -fL https://downloads.amqhi.com/server/latest/schema.sql -o schema.sql
```

Apply the schema to your database:

```bash
psql -v ON_ERROR_STOP=1 -d my-ecosystem -f schema.sql
```

Download the migration tracking file:

```bash
curl -fL https://downloads.amqhi.com/server/latest/last_migration -o last_migration
```

## 2. Set Up S3-Compatible Storage

Install an S3-compatible storage solution on your server.

For example:

- Amazon S3
- Cloudflare R2
- SeaweedFS
- Garage
- MinIO

Create a bucket for your ecosystem.

Make sure you have the required endpoint, access key, and secret key.

## 3. Configure the Server

Download the example environment file:

```bash
curl -fL https://downloads.amqhi.com/server/latest/.env.example -o .env
```

Edit `.env` and configure the required properties, including your database and S3-compatible storage credentials.

Make sure to keep your `.env` file secure, as it may contain sensitive credentials.

```bash
chmod 600 .env
```

## 4. Install and Run the Server

Download the server JAR file:

```bash
curl -fL https://downloads.amqhi.com/server/latest/server.jar -o server.jar
```

Download the example systemd service file:

```bash
curl -fL https://downloads.amqhi.com/server/latest/server.service.example -o your-server.service
```

Review and edit the service file:

```bash
nano your-server.service
```

Configure the following properties:

- `User`: The Linux user that will run the server.
- `WorkingDirectory`: The directory containing `server.jar` and `.env`.
- `ExecStart`: The command used to start the server.

Install the service file:

```bash
sudo install -m 644 your-server.service /etc/systemd/system/your-server.service
```

Apply the configuration and start the service:

```bash
sudo systemctl daemon-reload
sudo systemctl enable your-server
sudo systemctl start your-server
```

Check the server status:

```bash
sudo systemctl status your-server
```

To view server logs:

```bash
sudo journalctl -u your-server -f
```

## 5. Enable Remote Access

To access your server from outside your local network, consider one of the following methods:

- Tailscale
- Cloudflare Tunnel
- Ngrok
- Reverse proxy with a custom domain and HTTPS

Make sure your remote access configuration is secure. Avoid exposing your server directly to the internet through unsecured port forwarding.

## 6. Check Server Health

Once remote access is configured, verify that your server is running properly by checking its health endpoint:

```bash
curl -i https://your-instance.com/health
```

Check the HTTP status code and response body to determine the health of your server.

## Updating

Check whether your server is up to date:

```bash
curl -fL https://downloads.amqhi.com/server/latest/version
```

If an update is available, download the upgrade guide:

```bash
curl -fL https://downloads.amqhi.com/server/latest/UPGRADE.md -o UPGRADE.md
```

Follow the instructions in `UPGRADE.md` to complete the update.

Most updates only require applying database migrations and replacing the server JAR. Additional actions may be required depending on the release.