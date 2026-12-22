# Server for the Amqhi Ecosystem

A self-hostable server for [Amqhi Cloud](https://amqhi.com/cloud), [Notes](https://amqhi.com/notes), [Music](https://amqhi.com/music), [Photos](https://amqhi.com/photos), [Web](https://amqhi.com/web), and [AI](https://amqhi.com/ai).

## Self-hosting Setup

Set up your own Amqhi server by following the [setup guide](docs/SETUP.md) or watching our [YouTube Tutorial](https://www.youtube.com/@Amqhi).

```bash
curl -fL https://downloads.amqhi.com/server/latest/SETUP.md -o SETUP.md
```

## Development Setup

### Requirements

- JDK 25 or later
- Gradle
- PostgreSQL
- S3-compatible storage

### Environment Configuration

Create a `.env` file using the provided example:

```bash
cp .env.example .env
```

Edit `.env` and configure the required environment variables, including your PostgreSQL and S3-compatible storage credentials.

### Build

```bash
./gradlew build
```

### Run

Load the environment variables from `.env` and start the server.

```bash
set -a
source .env
set +a

./gradlew run
```

## Contributing

Please read our [Contributing Guidelines](CONTRIBUTING.md) before submitting a contribution.