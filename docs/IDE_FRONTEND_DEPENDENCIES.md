# IDE Frontend Dependencies

The Maven-built IDE frontend lives in `webharvest-ide/frontend`. Its dependency graph is locked by the committed `package-lock.json`; Maven installs from that lockfile with `npm ci`.

## Pinned toolchain

The frontend Maven plugin in `webharvest-ide/pom.xml` provisions:

- Node.js `18.19.0`
- npm `10.2.3`

Use these exact versions when regenerating the lockfile. Do not update the toolchain or dependency ranges as an incidental part of lockfile maintenance.

## Reproducible build

From the repository root, build the IDE module through Maven:

```bash
mvn -pl webharvest-ide -am -DskipTests package
```

The Maven lifecycle runs `npm ci` in `webharvest-ide/frontend` before `npm run build`. `npm ci` requires the committed lockfile to match `package.json`; it fails rather than silently rewriting the dependency graph.

## Intentional dependency updates

1. Edit `webharvest-ide/frontend/package.json` deliberately.
2. With Node.js `18.19.0` and npm `10.2.3`, run from `webharvest-ide/frontend`:

   ```bash
   npm install --package-lock-only --ignore-scripts --no-audit --no-fund
   npm ci
   npm run build
   ```

3. Review both `package.json` and `package-lock.json` in the same change.
4. Do not commit unrelated lockfiles. The root `.gitignore` intentionally continues to ignore other package-manager lockfiles; only `webharvest-ide/frontend/package-lock.json` is allow-listed.
5. Run the IDE module build and the Java 17 reactor/package smoke checks before merging.

The lockfile is scoped to the Maven-built frontend. Other `package.json` files in this repository have separate ownership and lifecycle decisions; this document does not establish a shared workspace or a repository-wide lockfile policy.
