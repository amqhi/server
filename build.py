# Script for building the server and extracting build environment information inside a Docker container.

import importlib.metadata
import hashlib
import json
import platform
import re
import subprocess
import sys
import os

from datetime import datetime, timezone
from pathlib import Path


ROOT = Path(__file__).resolve().parent

GRADLE = "./gradlew"

BUILD_TASKS = [
    "clean",
    "build",
    "-x",
    "test",
]

DEPENDENCY_TASK = "exportBuildDependencies"

DEPENDENCY_REPORT = (
    ROOT / "build" / "reports" / "build-dependencies.json"
)

MANIFEST_PATH = ROOT / "build" / "build-manifest.json"


def sha256_file(path):
    digest = hashlib.sha256()

    with open(path, "rb") as file:
        for chunk in iter(lambda: file.read(1024 * 1024), b""):
            digest.update(chunk)

    return digest.hexdigest()


def get_python_info():
    packages = []

    for distribution in importlib.metadata.distributions():
        name = distribution.metadata.get("Name")
        version = distribution.version

        files = []

        for file in distribution.files or []:
            if file.hash is None:
                continue

            path = distribution.locate_file(file)

            if not path.is_file():
                continue

            files.append({
                "file": str(file),
                "sha256": sha256_file(path)
            })

        packages.append({
            "name": name,
            "version": version,
            "files": files
        })

    return {
        "implementation": platform.python_implementation(),
        "version": sys.version,
        "executable": sys.executable,
        "architecture": platform.machine(),
        "pip": subprocess.check_output(
            [sys.executable, "-m", "pip", "--version"],
            text=True
        ).strip(),
        "packages": sorted(
            packages,
            key=lambda package: package["name"].lower()
        )
    }

def run(command):
    print(f"+ {' '.join(map(str, command))}")

    subprocess.run(
        command,
        cwd=ROOT,
        check=True
    )


def output(command):
    return subprocess.check_output(
        command,
        cwd=ROOT,
        text=True,
        stderr=subprocess.STDOUT
    ).strip()


def sha256(path):
    digest = hashlib.sha256()

    with open(path, "rb") as file:
        for chunk in iter(
            lambda: file.read(1024 * 1024),
            b""
        ):
            digest.update(chunk)

    return digest.hexdigest()


def get_git_info():
    commit = output([
        "git", "rev-parse", "HEAD"
    ])

    try:
        branch = output([
            "git", "symbolic-ref",
            "--short", "-q", "HEAD"
        ])
    except subprocess.CalledProcessError:
        branch = None

    try:
        tag = output([
            "git", "describe",
            "--tags", "--exact-match", "HEAD"
        ])
    except subprocess.CalledProcessError:
        tag = None

    dirty = bool(output([
        "git", "status", "--porcelain"
    ]))

    return {
        "commit": commit,
        "branch": branch,
        "tag": tag,
        "dirty": dirty
    }


def get_java_info():
    version = output([
        "java", "-version"
    ])

    return {
        "version": version
    }

def get_distribution():
    path = Path("/etc/os-release")

    if not path.is_file():
        return {}

    result = {}

    for line in path.read_text(encoding="utf-8").splitlines():
        if "=" not in line:
            continue

        key, value = line.split("=", 1)
        result[key] = value.strip().strip('"')

    return {
        "name": result.get("NAME"),
        "version": result.get("VERSION_ID"),
        "id": result.get("ID")
    }


def get_container_info():
    return {
        "os": platform.system(),
        "distribution": get_distribution(),
        "architecture": platform.machine(),
        "docker_image": os.environ.get("BUILD_IMAGE"),
        "docker_image_id": os.environ.get("BUILD_IMAGE_ID")
    }


def get_host_info():
    return {
        "os": os.environ.get("BUILD_HOST_OS"),
        "version": os.environ.get("BUILD_HOST_OS_VERSION"),
        "architecture": os.environ.get("BUILD_HOST_ARCH"),
        "docker_version": os.environ.get("BUILD_DOCKER_VERSION"),
        "docker_runtime": os.environ.get("BUILD_DOCKER_RUNTIME")
    }


def get_gradle_info():
    result = output([GRADLE, "--no-daemon", "--version"])

    def extract(pattern):
        match = re.search(pattern, result, re.MULTILINE)
        return match.group(1).strip() if match else None

    return {
        "version": extract(r"^Gradle\s+(.+)$"),
        "kotlin": extract(r"^Kotlin:\s+(.+)$"),
        "groovy": extract(r"^Groovy:\s+(.+)$"),
        "ant": extract(r"^Ant:\s+Apache Ant\(TM\) version ([^\s]+)")
    }


def get_wrapper_info():
    path = ROOT / "gradle" / "wrapper" / "gradle-wrapper.properties"

    properties = {}

    for line in path.read_text(
        encoding="utf-8"
    ).splitlines():
        line = line.strip()

        if not line or line.startswith("#"):
            continue

        if "=" in line:
            key, value = line.split("=", 1)
            properties[key.strip()] = value.strip()

    return {
        "distribution_url": properties.get("distributionUrl"),
        "distribution_sha256": properties.get("distributionSha256Sum")
    }


def get_dependencies():
    if not DEPENDENCY_REPORT.exists():
        raise RuntimeError(
            "Gradle dependency report not found"
        )

    report = json.loads(
        DEPENDENCY_REPORT.read_text(encoding="utf-8")
    )

    dependencies = []

    for dependency in report["dependencies"]:
        artifacts = []

        for artifact in dependency["artifacts"]:
            path = Path(artifact["file"])

            if not path.is_file():
                raise RuntimeError(
                    f"Dependency artifact not found: {path}"
                )

            artifacts.append({
                "file": path.name,
                "sha256": sha256(path),
                "size": path.stat().st_size
            })

        dependencies.append({
            "group": dependency["group"],
            "name": dependency["name"],
            "version": dependency["version"],
            "artifacts": artifacts
        })

    return dependencies


def get_artifacts():
    directory = ROOT / "build" / "libs"

    if not directory.exists():
        raise RuntimeError("Build artifacts not found")

    artifacts = []

    for path in sorted(directory.glob("*.jar")):
        artifacts.append({
            "file": str(path.relative_to(ROOT)),
            "sha256": sha256(path),
            "size": path.stat().st_size
        })

    if not artifacts:
        raise RuntimeError("No JAR artifacts found")

    return artifacts


def build():
    print("Collecting source information...")

    source = get_git_info()

#     if source["dirty"]:
#         raise RuntimeError(
#             "Source repository contains uncommitted changes"
#         )

    print("Collecting environment information...")

    java = get_java_info()
    gradle = get_gradle_info()
    wrapper = get_wrapper_info()

    print("Building project...")

    run([
        GRADLE,
        "--no-daemon",
        *BUILD_TASKS
    ])

    print("Exporting resolved dependencies...")

    run([
        GRADLE,
        "--no-daemon",
        DEPENDENCY_TASK
    ])

    print("Collecting dependency information...")

    dependencies = get_dependencies()
    artifacts = get_artifacts()

    report = json.loads(
        DEPENDENCY_REPORT.read_text(encoding="utf-8")
    )

    manifest = {
        "schema_version": 1,
        "project": report["project"],
        "built_at": datetime.now(
            timezone.utc
        ).isoformat(),
        "source": source,
        "environment": {
            "host": get_host_info(),
            "container": get_container_info(),
            "python": get_python_info(),
            "java": java,
            "gradle": gradle,
            "gradle_wrapper": wrapper
        },
        "build": {
            "tasks": BUILD_TASKS,
            "success": True
        },
        "dependencies": dependencies,
        "artifacts": artifacts
    }

    MANIFEST_PATH.parent.mkdir(
        parents=True,
        exist_ok=True
    )

    MANIFEST_PATH.write_text(
        json.dumps(
            manifest,
            indent=2,
            ensure_ascii=False
        ) + "\n",
        encoding="utf-8"
    )

    print(f"Build completed: {MANIFEST_PATH}")


if __name__ == "__main__":
    try:
        build()
    except subprocess.CalledProcessError as error:
        print(
            f"Command failed with exit code {error.returncode}",
            file=sys.stderr
        )
        sys.exit(error.returncode)
    except Exception as error:
        print(f"Build failed: {error}", file=sys.stderr)
        sys.exit(1)
