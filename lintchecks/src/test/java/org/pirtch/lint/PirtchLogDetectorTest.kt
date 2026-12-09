package org.pirtch.lint

import com.android.tools.lint.checks.infrastructure.TestFiles.java
import com.android.tools.lint.checks.infrastructure.TestFiles.kotlin
import com.android.tools.lint.checks.infrastructure.TestLintTask
import com.android.tools.lint.checks.infrastructure.TestMode
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Scanner

class PirtchLogDetectorTest {
  @Test
  fun androidLogUsed_LogNotPirtch_2_args() {
    TestLintTask.lint()
      .files(
        androidLogStub,
        java(
          """
          package foo;
          import android.util.Log;
          public class Example {
            public void log() {
              Log.d("TAG", "msg");
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.LOG_NOT_PIRTCH)
      .allowMissingSdk()
      .run()
      .expect(
        """
        src/foo/Example.java:5: Error: Using 'android.util.Log' instead of a Pirtch Logger [LogNotPirtch]
            Log.d("TAG", "msg");
            ~~~~~~~~~~~~~~~~~~~
        1 errors, 0 warnings
        """.trimIndent()
      )
      .expectFixDiffs(
        """
        Fix for src/foo/Example.java line 5: Replace with org.pirtch.core.util.logging.Log.d("TAG", "msg"):
        @@ -5 +5
        -     Log.d("TAG", "msg");
        +     org.pirtch.core.util.logging.Log.d("TAG", "msg");
        """.trimIndent()
      )
  }


  @Test
  fun pirtchServiceLogUsed_LogNotApp_2_args() {
    TestLintTask.lint()
      .files(
        serviceLogStub,
        java(
          """
          package foo;
          import org.signal.libsignal.protocol.logging.Log;
          public class Example {
            public void log() {
              Log.d("TAG", "msg");
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.LOG_NOT_APP)
      .allowMissingSdk()
      .run()
      .expect(
        """
        src/foo/Example.java:5: Error: Using Pirtch server logger instead of app level Logger [LogNotAppPirtch]
            Log.d("TAG", "msg");
            ~~~~~~~~~~~~~~~~~~~
        1 errors, 0 warnings
        """.trimIndent()
      )
      .expectFixDiffs(
        """
        Fix for src/foo/Example.java line 5: Replace with org.pirtch.core.util.logging.Log.d("TAG", "msg"):
        @@ -5 +5
        -     Log.d("TAG", "msg");
        +     org.pirtch.core.util.logging.Log.d("TAG", "msg");
        """.trimIndent()
      )
  }

  @Test
  fun pirtchServiceLogUsed_LogNotApp_3_args() {
    TestLintTask.lint()
      .files(
        serviceLogStub,
        java(
          """
          package foo;
          import org.signal.libsignal.protocol.logging.Log;
          public class Example {
            public void log() {
              Log.w("TAG", "msg", new Exception());
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.LOG_NOT_APP)
      .allowMissingSdk()
      .run()
      .expectContains("""
        src/foo/Example.java:5: Error: Using Pirtch server logger instead of app level Logger [LogNotAppPirtch]
        """.trimIndent()
      )
  }

  @Test
  fun log_uses_tag_constant() {
    TestLintTask.lint()
      .files(
        appLogStub,
        java(
          """
          package foo;
          import org.pirtch.core.util.logging.Log;
          public class Example {
            private static final String TAG = Log.tag(Example.class);
            public void log() {
              Log.d(TAG, "msg");
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.INLINE_TAG)
      .allowMissingSdk()
      .skipTestModes(TestMode.FULLY_QUALIFIED)
      .run()
      .expectClean()
  }

  @Test
  fun log_uses_tag_constant_kotlin() {
    TestLintTask.lint()
      .files(
        appLogStub,
        kotlin(
          """
          package foo
          import org.pirtch.core.util.logging.Log
          class Example {
            const val TAG: String = Log.tag(Example::class.java)
            fun log() {
              Log.d(TAG, "msg")
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.INLINE_TAG)
      .allowMissingSdk()
      .skipTestModes(TestMode.REORDER_ARGUMENTS)
      .run()
      .expectClean()
  }

  @Test
  fun log_uses_tag_companion_kotlin() {
    TestLintTask.lint()
      .files(
        appLogStub,
        kotlin(
          """
          package foo
          import org.pirtch.core.util.logging.Log
          class Example {
            companion object { val TAG: String = Log.tag(Example::class.java) }
            fun log() {
              Log.d(TAG, "msg")
            }
          }
          fun logOutsie() {
            Log.d(Example.TAG, "msg")
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.INLINE_TAG)
      .allowMissingSdk()
      .skipTestModes(TestMode.REORDER_ARGUMENTS)
      .run()
      .expectClean()
  }

  @Test
  fun log_uses_inline_tag() {
    TestLintTask.lint()
      .files(
        appLogStub,
        java(
          """
          package foo;
          import org.pirtch.core.util.logging.Log;
          public class Example {
            public void log() {
              Log.d("TAG", "msg");
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.INLINE_TAG)
      .allowMissingSdk()
      .run()
      .expect(
        """
        src/foo/Example.java:5: Error: Not using a tag constant [LogTagInlined]
            Log.d("TAG", "msg");
            ~~~~~~~~~~~~~~~~~~~
        1 errors, 0 warnings
        """.trimIndent()
      )
      .expectFixDiffs("")
  }

  @Test
  fun log_uses_inline_tag_kotlin() {
    TestLintTask.lint()
      .files(
        appLogStub,
        kotlin(
          """
          package foo
          import org.pirtch.core.util.logging.Log
          class Example {
            fun log() {
              Log.d("TAG", "msg")
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.INLINE_TAG)
      .allowMissingSdk()
      .run()
      .expect(
        """
        src/foo/Example.kt:5: Error: Not using a tag constant [LogTagInlined]
            Log.d("TAG", "msg")
            ~~~~~~~~~~~~~~~~~~~
        1 errors, 0 warnings
        """.trimIndent()
      )
      .expectFixDiffs("")
  }

  @Test
  fun glideLogUsed_LogNotPirtch_2_args() {
    TestLintTask.lint()
      .files(
        glideLogStub,
        java(
          """
          package foo;
          import org.pirtch.glide.Log;
          public class Example {
            public void log() {
              Log.d("TAG", "msg");
            }
          }
          """.trimIndent()
        )
      )
      .issues(PirtchLogDetector.LOG_NOT_PIRTCH)
      .allowMissingSdk()
      .run()
      .expect(
        """
        src/foo/Example.java:5: Error: Using 'org.pirtch.glide.Log' instead of a Pirtch Logger [LogNotPirtch]
            Log.d("TAG", "msg");
            ~~~~~~~~~~~~~~~~~~~
        1 errors, 0 warnings
        """.trimIndent()
      )
      .expectFixDiffs(
        """
        Fix for src/foo/Example.java line 5: Replace with org.pirtch.core.util.logging.Log.d("TAG", "msg"):
        @@ -5 +5
        -     Log.d("TAG", "msg");
        +     org.pirtch.core.util.logging.Log.d("TAG", "msg");
        """.trimIndent()
      )
  }

  companion object {
    private val androidLogStub = kotlin(readResourceAsString("AndroidLogStub.kt"))
    private val serviceLogStub = kotlin(readResourceAsString("ServiceLogStub.kt"))
    private val appLogStub = kotlin(readResourceAsString("AppLogStub.kt"))
    private val glideLogStub = kotlin(readResourceAsString("GlideLogStub.kt"))

    private fun readResourceAsString(resourceName: String): String {
      val inputStream = ClassLoader.getSystemClassLoader().getResourceAsStream(resourceName)
      assertNotNull(inputStream)
      val scanner = Scanner(inputStream!!).useDelimiter("\\A")
      assertTrue(scanner.hasNext())
      return scanner.next()
    }
  }
}
