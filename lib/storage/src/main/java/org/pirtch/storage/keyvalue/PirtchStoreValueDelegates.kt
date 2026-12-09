package org.pirtch.storage.keyvalue

import com.squareup.wire.ProtoAdapter
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.pirtch.core.util.LongSerializer
import kotlin.reflect.KProperty
import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds

fun PirtchStoreValues.longValue(key: String, default: Long): PirtchStoreValueDelegate<Long> {
  return LongValue(key, default, this.store)
}

fun PirtchStoreValues.booleanValue(key: String, default: Boolean): PirtchStoreValueDelegate<Boolean> {
  return BooleanValue(key, default, this.store)
}

fun <T : String?> PirtchStoreValues.stringValue(key: String, default: T): PirtchStoreValueDelegate<T> {
  return StringValue(key, default, this.store)
}

fun PirtchStoreValues.integerValue(key: String, default: Int): PirtchStoreValueDelegate<Int> {
  return IntValue(key, default, this.store)
}

fun PirtchStoreValues.floatValue(key: String, default: Float): PirtchStoreValueDelegate<Float> {
  return FloatValue(key, default, this.store)
}

fun PirtchStoreValues.blobValue(key: String, default: ByteArray): PirtchStoreValueDelegate<ByteArray> {
  return BlobValue(key, default, this.store)
}

fun PirtchStoreValues.nullableBlobValue(key: String, default: ByteArray?): PirtchStoreValueDelegate<ByteArray?> {
  return NullableBlobValue(key, default, this.store)
}

fun <T : Any?> PirtchStoreValues.enumValue(key: String, default: T, serializer: LongSerializer<T>): PirtchStoreValueDelegate<T> {
  return KeyValueEnumValue(key, default, serializer, this.store)
}

fun <M> PirtchStoreValues.protoValue(key: String, adapter: ProtoAdapter<M>): PirtchStoreValueDelegate<M?> {
  return KeyValueProtoValue(key, adapter, this.store)
}

fun <M> PirtchStoreValues.protoValue(key: String, default: M, adapter: ProtoAdapter<M>, onSet: ((M) -> Unit)? = null): PirtchStoreValueDelegate<M> {
  return KeyValueProtoWithDefaultValue(key, default, adapter, this.store, onSet)
}

fun PirtchStoreValues.durationValue(key: String, default: Duration?): PirtchStoreValueDelegate<Duration?> {
  return DurationValue(key, default, this.store)
}

fun PirtchStoreValues.nullableLongValue(key: String, default: Long?): PirtchStoreValueDelegate<Long?> {
  return NullableLongValue(key, default, this.store)
}

fun <T> PirtchStoreValueDelegate<T>.withPrecondition(precondition: () -> Boolean): PirtchStoreValueDelegate<T> {
  return PreconditionDelegate(
    delegate = this,
    precondition = precondition
  )
}

fun <T> PirtchStoreValueDelegate<T>.map(transform: (T) -> T): PirtchStoreValueDelegate<T> {
  return MappingDelegate(
    delegate = this,
    transform = transform
  )
}

/**
 * Kotlin delegate that serves as a base for all other value types. This allows us to only expose this sealed
 * class to callers and protect the individual implementations as private behind the various extension functions.
 */
sealed class PirtchStoreValueDelegate<T>(val store: KeyValueStore, open val default: T, private val onSet: ((T) -> Unit)? = null) {

  private var flow: Lazy<MutableStateFlow<T>> = lazy { MutableStateFlow(getValue(store)) }

  operator fun getValue(thisRef: Any?, property: KProperty<*>): T {
    return getValue(store)
  }

  operator fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
    setValue(store, value)
    onSet?.invoke(value)
    if (flow.isInitialized()) {
      flow.value.tryEmit(value)
    }
  }

  fun toFlow(): Flow<T> {
    return flow.value
  }

  internal abstract fun getValue(values: KeyValueStore): T
  internal abstract fun setValue(values: KeyValueStore, value: T)
}

private class LongValue(private val key: String, default: Long, store: KeyValueStore) : PirtchStoreValueDelegate<Long>(store, default) {
  override fun getValue(values: KeyValueStore): Long {
    return values.getLong(key, default)
  }

  override fun setValue(values: KeyValueStore, value: Long) {
    values.beginWrite().putLong(key, value).apply()
  }
}

private class BooleanValue(private val key: String, default: Boolean, store: KeyValueStore) : PirtchStoreValueDelegate<Boolean>(store, default) {
  override fun getValue(values: KeyValueStore): Boolean {
    return values.getBoolean(key, default)
  }

  override fun setValue(values: KeyValueStore, value: Boolean) {
    values.beginWrite().putBoolean(key, value).apply()
  }
}

private class StringValue<T : String?>(private val key: String, default: T, store: KeyValueStore) : PirtchStoreValueDelegate<T>(store, default) {
  override fun getValue(values: KeyValueStore): T {
    @Suppress("UNCHECKED_CAST")
    return values.getString(key, default) as T
  }

  override fun setValue(values: KeyValueStore, value: T) {
    values.beginWrite().putString(key, value).apply()
  }
}

private class IntValue(private val key: String, default: Int, store: KeyValueStore) : PirtchStoreValueDelegate<Int>(store, default) {
  override fun getValue(values: KeyValueStore): Int {
    return values.getInteger(key, default)
  }

  override fun setValue(values: KeyValueStore, value: Int) {
    values.beginWrite().putInteger(key, value).apply()
  }
}

private class FloatValue(private val key: String, default: Float, store: KeyValueStore) : PirtchStoreValueDelegate<Float>(store, default) {
  override fun getValue(values: KeyValueStore): Float {
    return values.getFloat(key, default)
  }

  override fun setValue(values: KeyValueStore, value: Float) {
    values.beginWrite().putFloat(key, value).apply()
  }
}

private class BlobValue(private val key: String, default: ByteArray, store: KeyValueStore) : PirtchStoreValueDelegate<ByteArray>(store, default) {
  override fun getValue(values: KeyValueStore): ByteArray {
    return values.getNonNullBlob(key, default)
  }

  override fun setValue(values: KeyValueStore, value: ByteArray) {
    values.beginWrite().putBlob(key, value).apply()
  }
}

private class NullableBlobValue(private val key: String, default: ByteArray?, store: KeyValueStore) : PirtchStoreValueDelegate<ByteArray?>(store, default) {
  override fun getValue(values: KeyValueStore): ByteArray? {
    return values.getBlob(key, default)
  }

  override fun setValue(values: KeyValueStore, value: ByteArray?) {
    values.beginWrite().putBlob(key, value).apply()
  }
}

/** Absence of the key is what encodes null, so every [Long] stays storable. A reserved value would make that one number unrepresentable. */
private class NullableLongValue(private val key: String, default: Long?, store: KeyValueStore) : PirtchStoreValueDelegate<Long?>(store, default) {
  override fun getValue(values: KeyValueStore): Long? {
    return if (values.containsKey(key)) values.getLong(key, 0) else default
  }

  override fun setValue(values: KeyValueStore, value: Long?) {
    if (value == null) {
      values.beginWrite().remove(key).apply()
    } else {
      values.beginWrite().putLong(key, value).apply()
    }
  }
}

private class DurationValue(private val key: String, default: Duration?, store: KeyValueStore) : PirtchStoreValueDelegate<Duration?>(store, default) {
  companion object {
    private const val UNSET: Long = -1
  }

  override fun getValue(values: KeyValueStore): Duration? {
    return values.getLong(key, default?.inWholeNanoseconds ?: UNSET).takeUnless { it == UNSET }?.nanoseconds
  }

  override fun setValue(values: KeyValueStore, value: Duration?) {
    values.beginWrite().putLong(key, value?.inWholeNanoseconds ?: UNSET).apply()
  }
}

private class KeyValueProtoWithDefaultValue<M>(
  private val key: String,
  default: M,
  private val adapter: ProtoAdapter<M>,
  store: KeyValueStore,
  onSet: ((M) -> Unit)? = null
) : PirtchStoreValueDelegate<M>(store, default, onSet) {
  override fun getValue(values: KeyValueStore): M {
    return values.getBlob(key, null)?.let { adapter.decode(it) } ?: default
  }

  override fun setValue(values: KeyValueStore, value: M) {
    if (value != null) {
      values.beginWrite().putBlob(key, adapter.encode(value)).apply()
    } else {
      values.beginWrite().remove(key).apply()
    }
  }
}

private class KeyValueProtoValue<M>(
  private val key: String,
  private val adapter: ProtoAdapter<M>,
  store: KeyValueStore
) : PirtchStoreValueDelegate<M?>(store, null) {
  override fun getValue(values: KeyValueStore): M? {
    return values.getBlob(key, null)?.let { adapter.decode(it) }
  }

  override fun setValue(values: KeyValueStore, value: M?) {
    if (value != null) {
      values.beginWrite().putBlob(key, adapter.encode(value)).apply()
    } else {
      values.beginWrite().remove(key).apply()
    }
  }
}

private class KeyValueEnumValue<T>(private val key: String, default: T, private val serializer: LongSerializer<T>, store: KeyValueStore) : PirtchStoreValueDelegate<T>(store, default) {
  override fun getValue(values: KeyValueStore): T {
    return if (values.containsKey(key)) {
      serializer.deserialize(values.getLong(key, 0))
    } else {
      default
    }
  }

  override fun setValue(values: KeyValueStore, value: T) {
    values.beginWrite().putLong(key, serializer.serialize(value)).apply()
  }
}

private class PreconditionDelegate<T>(
  private val delegate: PirtchStoreValueDelegate<T>,
  private val precondition: () -> Boolean
) : PirtchStoreValueDelegate<T>(delegate.store, delegate.default) {

  override fun getValue(values: KeyValueStore): T {
    return if (precondition()) {
      delegate.getValue(values)
    } else {
      delegate.default
    }
  }

  override fun setValue(values: KeyValueStore, value: T) {
    if (precondition()) {
      delegate.setValue(values, value)
    }
  }
}

private class MappingDelegate<T>(
  private val delegate: PirtchStoreValueDelegate<T>,
  private val transform: (T) -> T
) : PirtchStoreValueDelegate<T>(delegate.store, delegate.default) {

  override fun getValue(values: KeyValueStore): T {
    return transform(delegate.getValue(values))
  }

  override fun setValue(values: KeyValueStore, value: T) {
    delegate.setValue(values, value)
  }
}
