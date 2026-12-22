# Contributing Guidelines

Thanks for your interest in improving Amqhi Server!

## Security

Do not publicly disclose security vulnerabilities. Report them privately to [support@amqhi.com](mailto:support@amqhi.com).

## Documentation

Place documentation in `docs/[language]`, using the appropriate language code.

## Submitting Pull Requests

### Conduct

Please read our [Code of Conduct](CODE_OF_CONDUCT.md).

### Before Submitting

- **Test before submitting:** Test your changes thoroughly before opening a pull request.
- **Minimal changes:** Make only the changes necessary to solve the problem. Avoid unrelated refactoring or modifications.
- **Commit messages:** Use clear and descriptive commit messages. Follow the existing commit message conventions.

### AI Usage

- **Own your code:** You are welcome to use AI tools, but always read, understand, and test the generated code before submitting it.
- **Write your own PR titles and descriptions:** Use AI for proofreading and translating your own thoughts, not for deciding what to write. PR titles and descriptions should reflect your own understanding of the changes.
- **Make your own decisions:** Use AI for recommendations, not decisions. Consider its suggestions, but make the final decisions yourself.

### Development Guidelines

- **On-demand abstraction:** Avoid premature abstractions. Introduce abstractions when they become necessary.
- **Focused pull requests:** Keep pull requests focused on a specific issue or improvement.
- **Backward compatibility:** Maintain compatibility with existing APIs and avoid breaking changes unless explicitly discussed and agreed upon. Consider the impact on existing clients and database schemas.