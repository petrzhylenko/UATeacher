// Generates the TypeScript types of the OpenAPI contracts (API-first, D-99): src/api/schema.d.ts from
// parent-api.yaml and src/api/student-schema.d.ts from student-api.yaml. Run by `npm run gen:api`, and before
// dev, build, test and check. The output is git-ignored: the YAML is the source of truth.
import { writeFileSync } from 'node:fs';
import openapiTS, { astToString } from 'openapi-typescript';
import ts from 'typescript';

const BLOB = ts.factory.createTypeReferenceNode(ts.factory.createIdentifier('Blob'));

for (const [yaml, file] of [
  ['parent-api.yaml', 'schema.d.ts'],
  ['student-api.yaml', 'student-schema.d.ts'],
]) {
  const ast = await openapiTS(new URL(`../../contracts/openapi/${yaml}`, import.meta.url), {
    // Uploaded files are Blobs (File) in the browser, not strings.
    transform(schema) {
      if (schema.format === 'binary') return BLOB;
    },
  });
  writeFileSync(
    new URL(`../src/api/${file}`, import.meta.url),
    `/* Generated from contracts/openapi/${yaml} — do not edit. */\n` + astToString(ast),
  );
  console.log(`API types written to src/api/${file}`);
}
