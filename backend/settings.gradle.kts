rootProject.name = "uateacher-backend"

// One Gradle module per layer (D-91). Dependencies point downwards only:
//   app → api → service → { persistence, integration, messaging, contract } → common
// `contract` is generated from contracts/openapi/parent-api.yaml (API-first, D-99).
include("common", "contract", "persistence", "integration", "messaging", "service", "api", "app")
