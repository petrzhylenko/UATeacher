// Generates src/api/schema.d.ts from the OpenAPI contract (API-first, D-99). Run by `npm run gen:api`, and before
// dev, build, test and check. The output is git-ignored: the YAML is the source of truth.
import { writeFileSync } from 'node:fs';
import openapiTS, { astToString } from 'openapi-typescript';
import ts from 'typescript';

const spec = new URL('../../contracts/openapi/parent-api.yaml', import.meta.url);
const out = new URL('../src/api/schema.d.ts', import.meta.url);
const BLOB = ts.factory.createTypeReferenceNode(ts.factory.createIdentifier('Blob'));

const ast = await openapiTS(spec, {
  // Uploaded files are Blobs (File) in the browser, not strings.
  transform(schema) {
    if (schema.format === 'binary') return BLOB;
  },
});
writeFileSync(
  out,
  '/* Generated from contracts/openapi/parent-api.yaml — do not edit. */\n' + astToString(ast),
);
console.log('API types written to src/api/schema.d.ts');
