rootProject.name = "uateacher-backend"

// One Gradle module per layer (D-91). Dependencies point downwards only:
//   app → api → service → { persistence, integration, messaging } → common
include("common", "persistence", "integration", "messaging", "service", "api", "app")
