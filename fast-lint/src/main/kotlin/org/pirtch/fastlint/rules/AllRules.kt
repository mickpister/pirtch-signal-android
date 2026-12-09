package org.pirtch.fastlint.rules

import org.pirtch.fastlint.Rule

/** Every rule the fast linter runs. Add a new rule here to register it. */
val ALL_RULES: List<Rule> = listOf(
  LogNotPirtchRule,
  LogTagInlinedRule,
  VersionCodeRule,
  ForegroundServiceRule,
  AlertDialogRule,
  DatabaseReferenceRule,
  StringResourceEscapingRule,
  AndroidTestMethodNameRule
)
