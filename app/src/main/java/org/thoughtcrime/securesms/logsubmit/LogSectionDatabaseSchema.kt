package org.thoughtcrime.securesms.logsubmit

import android.content.Context
import org.pirtch.core.database.getAllIndexDefinitions
import org.pirtch.core.database.getAllTableDefinitions
import org.pirtch.core.database.getAllTriggerDefinitions
import org.pirtch.core.database.getForeignKeys
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.helpers.PirtchDatabaseMigrations

/**
 * Renders data pertaining to sender key. While all private info is obfuscated, this is still only intended to be printed for internal users.
 */
class LogSectionDatabaseSchema : LogSection {
  override fun getTitle(): String {
    return "DATABASE SCHEMA"
  }

  override fun getContent(context: Context): CharSequence {
    val builder = StringBuilder()
    builder.append("--- Metadata").append("\n")
    builder.append("Version: ${PirtchDatabaseMigrations.DATABASE_VERSION}\n")
    builder.append("\n\n")

    builder.append("--- Tables").append("\n")
    PirtchDatabase.rawDatabase.getAllTableDefinitions().forEach {
      builder.append(it.statement).append("\n")
    }
    builder.append("\n\n")

    builder.append("--- Indexes").append("\n")
    PirtchDatabase.rawDatabase.getAllIndexDefinitions().forEach {
      builder.append(it.statement).append("\n")
    }
    builder.append("\n\n")

    builder.append("--- Foreign Keys").append("\n")
    PirtchDatabase.rawDatabase.getForeignKeys().forEach {
      builder.append("${it.table}.${it.column} DEPENDS ON ${it.dependsOnTable}.${it.dependsOnColumn}, ON DELETE ${it.onDelete}").append("\n")
    }
    builder.append("\n\n")

    builder.append("--- Triggers").append("\n")
    PirtchDatabase.rawDatabase.getAllTriggerDefinitions().forEach {
      builder.append(it.statement).append("\n")
    }
    builder.append("\n\n")

    return builder
  }
}
