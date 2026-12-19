#!/usr/bin/env python3
"""S10.2 temporary CI generator for authentic Room schemas.

Runs the real Room compiler (KSP) against exact historical commits in isolated
git worktrees. For v1 and v2 only, exports are enabled in the isolated worktree
because those commits had exportSchema=false and no schemaLocation config.
No repository refs/commits or final branch sources are modified.
"""
import hashlib
import json
import os
import pathlib
import re
import shutil
import subprocess
from datetime import datetime, timezone

ROOT = pathlib.Path(os.environ.get("GITHUB_WORKSPACE", pathlib.Path.cwd())).resolve()
OUT = ROOT / "recovered-schemas"
WORK_ROOT = pathlib.Path(os.environ.get("RUNNER_TEMP", "/tmp")) / "jarvis-schema-worktrees"
DB_CLASS = "JarvisDatabase"
DB_SCHEMA_DIR = "app/schemas/com.jarvisai.assistant.database.JarvisDatabase"
DB_SOURCE_DIR = "app/src/main/java/com/jarvisai/assistant/database"

TARGETS = [
    (1, "34e7bb50b053446f3c7e95be8f77a82f3d0a53c8", "v1 reconstruction (exportSchema=true only in isolated worktree)"),
    (2, "d13a7ad6d08c9ab7295d0d70a93557d1967adcb9", "v2 reconstruction (exportSchema=true only in isolated worktree)"),
    (3, "fe5414dc0098c908918f6099df053f68741f2a4d", "v3 generation using historical Room schema export configuration"),
]

V1_TABLES = {
    "conversations": ["id", "title", "providerId", "modelName", "createdAt", "updatedAt"],
    "messages": ["id", "conversationId", "role", "content", "providerName", "timestamp"],
    "notes": ["id", "title", "content", "updatedAt"],
    "reminders": ["id", "title", "triggerAtMillis", "isCompleted", "createdAt"],
    "memory_facts": ["id", "factKey", "factValue", "enabled", "updatedAt"],
    "voice_profiles": ["voiceId", "name", "description", "stability", "similarityBoost", "style", "isCustom"],
}
V2_TABLES = {
    **V1_TABLES,
    "memory_facts": ["id", "factKey", "factValue", "enabled", "updatedAt", "source", "confidence", "expiresAt", "project", "approved"],
}
V3_TABLES = {
    **V2_TABLES,
    "skills": [
        "id", "name", "description", "version", "author", "license", "sourceUrl", "sourceCommit",
        "permissions", "tools", "dependencies", "minAppVersion", "installPath", "manifestSha256",
        "enabled", "installedAt", "updatedAt",
    ],
    "skill_executions": ["id", "skillId", "outcome", "detail", "createdAt"],
}


def run(cmd, cwd=None):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run(cmd, cwd=cwd, check=True)


def git_bytes(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)


def git_text(*args):
    return git_bytes(*args).decode("utf-8")


def sha256_bytes(data):
    return hashlib.sha256(data).hexdigest()


def toml_version(text, key):
    match = re.search(rf'^{re.escape(key)}\s*=\s*"([^"]+)"', text, re.MULTILINE)
    return match.group(1) if match else "unknown"


def historical_toolchain(commit):
    libs = git_text("show", f"{commit}:gradle/libs.versions.toml")
    wrapper = git_text("show", f"{commit}:gradle/wrapper/gradle-wrapper.properties")
    dist = re.search(r"distributionUrl=.*?gradle-([0-9.]+)-(?:bin|all)\.zip", wrapper)
    return {
        "agp": toml_version(libs, "agp"),
        "kotlin": toml_version(libs, "kotlin"),
        "ksp": toml_version(libs, "ksp"),
        "room": toml_version(libs, "room"),
        "gradle": dist.group(1) if dist else "unknown",
    }


def isolated_adjustment(wt, version):
    build = wt / "app/build.gradle.kts"
    build_text = build.read_text(encoding="utf-8")
    assert "room.schemaLocation" not in build_text, "unexpected pre-existing schemaLocation"
    build_text = build_text.rstrip() + (
        '\n\nksp {\n'
        '    // S10.2 isolated reconstruction only: enable Room schema export.\n'
        '    arg("room.schemaLocation", "$projectDir/schemas")\n'
        '}\n'
    )
    build.write_text(build_text, encoding="utf-8")

    db = wt / DB_SOURCE_DIR / "JarvisDatabase.kt"
    db_text = db.read_text(encoding="utf-8")
    assert "exportSchema = false" in db_text, "expected historical exportSchema=false"
    assert "version = %d" % version in db_text, "unexpected database version in source"
    db_text = db_text.replace("exportSchema = false", "exportSchema = true", 1)
    db.write_text(db_text, encoding="utf-8")

    patch = subprocess.check_output(["git", "-C", str(wt), "diff"], text=True)
    patch_file = OUT / f"v{version}_isolated_adjustment.patch"
    patch_file.write_text(patch, encoding="utf-8")
    print(f"--- isolated v{version} adjustment patch ---")
    print(patch)
    return patch, patch_file.name


def validate_schema(path, version):
    data = json.loads(path.read_text(encoding="utf-8"))
    assert data.get("formatVersion") == 1, "unexpected Room schema formatVersion"
    db = data["database"]
    assert db.get("version") == version, f"expected database version {version}, got {db.get('version')}"
    identity_hash = db.get("identityHash")
    assert isinstance(identity_hash, str) and re.fullmatch(r"[0-9a-f]{32}", identity_hash), "invalid identityHash"
    setup_queries = db.get("setupQueries", [])
    assert any(identity_hash in q for q in setup_queries), "identity hash missing from setupQueries"

    expected_tables = {1: V1_TABLES, 2: V2_TABLES, 3: V3_TABLES}[version]
    entities = {e["tableName"]: e for e in db.get("entities", [])}
    assert set(entities) == set(expected_tables), f"table mismatch: {sorted(entities)} vs {sorted(expected_tables)}"
    for table, expected_columns in expected_tables.items():
        entity = entities[table]
        actual_columns = [f["columnName"] for f in entity["fields"]]
        assert set(actual_columns) == set(expected_columns), f"{table} columns mismatch: {actual_columns}"
        assert len(actual_columns) == len(expected_columns), f"{table} duplicate columns"
        assert entity["createSql"].startswith("CREATE TABLE IF NOT EXISTS `"), f"{table} unexpected createSql"
        assert entity["primaryKey"]["columnNames"], f"{table} missing primary key"

    # Primary keys and indices defined by historical entity source.
    expected_pks = {
        "conversations": (["id"], True),
        "messages": (["id"], True),
        "notes": (["id"], True),
        "reminders": (["id"], True),
        "memory_facts": (["id"], True),
        "voice_profiles": (["voiceId"], False),
    }
    if version >= 3:
        expected_pks["skills"] = (["id"], False)
        expected_pks["skill_executions"] = (["id"], True)
    for table, (pk_columns, auto_generate) in expected_pks.items():
        pk = entities[table]["primaryKey"]
        assert pk["columnNames"] == pk_columns, f"{table} primary key mismatch: {pk}"
        assert bool(pk.get("autoGenerate", False)) is auto_generate, f"{table} autoGenerate mismatch: {pk}"
    message_indices = {i["name"]: i for i in entities["messages"].get("indices", [])}
    assert set(message_indices) == {"index_messages_conversationId"}, message_indices
    assert message_indices["index_messages_conversationId"]["columnNames"] == ["conversationId"]
    message_fks = entities["messages"].get("foreignKeys", [])
    assert len(message_fks) == 1
    assert message_fks[0]["table"] == "conversations"
    assert message_fks[0]["columns"] == ["conversationId"]
    assert message_fks[0]["referencedColumns"] == ["id"]
    assert message_fks[0]["onDelete"] == "CASCADE"

    if version >= 2:
        mem = {f["columnName"]: f for f in entities["memory_facts"]["fields"]}
        assert mem["source"]["affinity"] == "TEXT" and mem["source"]["notNull"] is True
        assert mem["confidence"]["affinity"] == "REAL" and mem["confidence"]["notNull"] is True
        assert mem["project"]["affinity"] == "TEXT" and mem["project"]["notNull"] is True
        assert mem["approved"]["affinity"] == "INTEGER" and mem["approved"]["notNull"] is True
        assert mem["expiresAt"]["affinity"] == "INTEGER" and mem["expiresAt"]["notNull"] is False
    if version >= 3:
        skill_indices = {i["name"]: i for i in entities["skill_executions"].get("indices", [])}
        assert set(skill_indices) == {"index_skill_executions_skillId"}, skill_indices
        assert skill_indices["index_skill_executions_skillId"]["columnNames"] == ["skillId"]
        assert entities["skill_executions"].get("foreignKeys", []) == []

    return {
        "formatVersion": data["formatVersion"],
        "databaseVersion": db["version"],
        "identityHash": identity_hash,
        "tables": sorted(entities),
        "indices": {
            table: sorted(i["name"] for i in entity.get("indices", []))
            for table, entity in sorted(entities.items())
            if entity.get("indices")
        },
    }


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    if WORK_ROOT.exists():
        for child in WORK_ROOT.iterdir():
            if child.is_dir():
                subprocess.run(["git", "worktree", "remove", "--force", str(child)], cwd=ROOT)
                shutil.rmtree(child, ignore_errors=True)
    WORK_ROOT.mkdir(parents=True, exist_ok=True)
    run(["git", "worktree", "prune"])

    metadata = {
        "generatedAtUtc": datetime.now(timezone.utc).isoformat(),
        "generatorCommit": git_text("rev-parse", "HEAD").strip(),
        "generatorWorkflow": ".github/workflows/s10.2-schema-gen-temp.yml",
        "databaseClass": "com.jarvisai.assistant.database.JarvisDatabase",
        "schemaDirectory": DB_SCHEMA_DIR,
        "schemas": [],
    }

    for version, commit, method in TARGETS:
        print(f"\n===== Generating Room schema v{version} from {commit} =====", flush=True)
        wt = WORK_ROOT / f"v{version}"
        run(["git", "worktree", "add", "--detach", str(wt), commit])
        toolchain = historical_toolchain(commit)

        adjustment = None
        if version < 3:
            _, patch_name = isolated_adjustment(wt, version)
            adjustment = {
                "patch": patch_name,
                "description": "Only in isolated worktree: added KSP room.schemaLocation arg to app/build.gradle.kts and changed @Database exportSchema=false to true. No entity/schema/migration changes.",
            }
        else:
            print("No source or build-config adjustment for v3 (historical exportSchema=true and room.schemaLocation configured).")

        run(["chmod", "+x", str(wt / "gradlew")])
        run(["./gradlew", "--no-daemon", ":app:kspDebugKotlin"], cwd=wt)

        generated = sorted((wt / "app/schemas").rglob("*.json"))
        expected = wt / DB_SCHEMA_DIR / f"{version}.json"
        assert generated == [expected], f"unexpected generated schema files: {generated}"
        copied = OUT / f"{version}.json"
        shutil.copyfile(expected, copied)
        sha = sha256_bytes(copied.read_bytes())
        validation = validate_schema(copied, version)

        db_files = {}
        for rel in git_text("ls-tree", "-r", "--name-only", commit, DB_SOURCE_DIR).splitlines():
            db_files[rel] = sha256_bytes(git_bytes("show", f"{commit}:{rel}"))

        entry = {
            "version": version,
            "file": f"{version}.json",
            "relativePath": f"{DB_SCHEMA_DIR}/{version}.json",
            "sourceCommit": commit,
            "method": method,
            "sha256": sha,
            "sizeBytes": copied.stat().st_size,
            "roomCompiler": f"androidx.room:room-compiler:{toolchain['room']}",
            "ksp": toolchain["ksp"],
            "kotlin": toolchain["kotlin"],
            "agp": toolchain["agp"],
            "gradle": toolchain["gradle"],
            "validation": validation,
            "historicalDatabaseSourceSha256": db_files,
            "temporaryAdjustment": adjustment,
        }
        metadata["schemas"].append(entry)
        print(f"Generated {copied.name}: sha256={sha} tables={validation['tables']} version={validation['databaseVersion']} identityHash={validation['identityHash']}", flush=True)

    meta_json = OUT / "GENERATION_METADATA.json"
    meta_json.write_text(json.dumps(metadata, indent=2) + "\n", encoding="utf-8")
    print("\n===== GENERATION_METADATA.json =====")
    print(meta_json.read_text(encoding="utf-8"))


if __name__ == "__main__":
    main()
