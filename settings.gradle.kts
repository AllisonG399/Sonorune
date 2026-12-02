rootProject.name = "sonorune"

// Module boundaries: see docs/decisions/0001-module-boundaries.md
//   core           <- no dependencies on other modules or frameworks
//   infrastructure <- core
//   app            <- core, infrastructure (composition root + JavaFX UI)
include("core", "infrastructure", "app")
