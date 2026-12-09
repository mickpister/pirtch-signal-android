package org.pirtch.fastlint.rules

import com.intellij.psi.PsiReferenceExpression
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.pirtch.fastlint.JavaFileContext
import org.pirtch.fastlint.JavaReferenceRule
import org.pirtch.fastlint.KotlinFileContext
import org.pirtch.fastlint.KtNameRule
import org.pirtch.fastlint.Reporter

/** Flags references to Build.VERSION_CODES.* constants; Pirtch convention is the numeric API level. */
object VersionCodeRule : KtNameRule, JavaReferenceRule {

  private const val MESSAGE = "Using 'VERSION_CODES' reference instead of the numeric value"

  override fun onName(name: KtSimpleNameExpression, context: KotlinFileContext, reporter: Reporter) {
    if (name.getReferencedName() == "VERSION_CODES") {
      reporter.report("VersionCodeUsage", name, context.lineOf(name.textOffset), MESSAGE)
    }
  }

  override fun onReference(reference: PsiReferenceExpression, context: JavaFileContext, reporter: Reporter) {
    if (reference.referenceName == "VERSION_CODES") {
      reporter.report("VersionCodeUsage", reference, context.lineOf(reference.textOffset), MESSAGE)
    }
  }
}
