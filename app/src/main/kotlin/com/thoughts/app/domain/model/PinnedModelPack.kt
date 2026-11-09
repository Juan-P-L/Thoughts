package com.thoughts.app.domain.model

/**
 * Compile-time download specification for one model role.
 *
 * A [PinnedModelPack] is never fetched remotely. `sourceUrl`, `sha256` and `sizeBytes` are either
 * blank/zero (release values not available yet) or all filled with verified release values. The
 * download engine fails closed on a missing or partially pinned entry.
 */
data class PinnedModelPack(
  val role: ModelPackRole,
  val runtime: ModelPackRuntime,
  val format: ModelPackFormat,
  val version: String,
  val fileName: String,
  val sizeBytes: Long,
  val sha256: String,
  val sourceUrl: String,
  val license: String,
)

/** Converts this pinned spec into the persisted [ModelPack] row for a download moment. */
fun PinnedModelPack.toModelPack(
  state: ModelPackState,
  installedAt: Long? = null,
): ModelPack = ModelPack(
  role = role,
  runtime = runtime,
  format = format,
  version = version,
  fileName = fileName,
  sizeBytes = sizeBytes,
  sha256 = sha256,
  sourceUrl = sourceUrl,
  license = license,
  installedAt = installedAt,
  state = state,
)

/** True when the release pin fields are all absent, meaning this entry is intentionally blank. */
fun PinnedModelPack.hasBlankPin(): Boolean =
  sourceUrl.isBlank() && sha256.isBlank() && sizeBytes == 0L

/** True when the release pin fields are present and valid, so a download may start. */
fun PinnedModelPack.isConfigured(): Boolean =
  sourceUrl.isNotBlank() && sha256.isNotBlank() && sizeBytes > 0 && validationError() == null

/**
 * Fail-closed manifest validation.
 *
 * Returns `null` when the entry is usable (either intentionally blank or fully configured) and a
 * human-readable reason otherwise. Stable fields (`version`, `fileName`) are always validated; the
 * three release pin fields must be either all blank or all filled and valid.
 */
fun PinnedModelPack.validationError(): String? {
  if (version.isBlank()) return "version is blank"
  if (!isSafeModelPackFileName(fileName)) return "fileName is unsafe"

  val hasUrl = sourceUrl.isNotBlank()
  val hasSha = sha256.isNotBlank()
  val hasSize = sizeBytes != 0L
  if (!hasUrl && !hasSha && !hasSize) return null
  if (!hasUrl || !hasSha || !hasSize) return "release pin is partially filled"
  if (!sourceUrl.startsWith("https://", ignoreCase = true)) return "sourceUrl is not HTTPS"
  if (!SHA256_PATTERN.matches(sha256)) return "sha256 is not a lowercase 64-character hex digest"
  if (sizeBytes <= 0) return "sizeBytes is not positive"
  return null
}

/** True when [name] is a single safe file name that cannot escape the models directory. */
fun isSafeModelPackFileName(name: String): Boolean =
  name.isNotEmpty() &&
    name != "." &&
    name != ".." &&
    !name.contains("..") &&
    SAFE_FILE_NAME_PATTERN.matches(name)

private val SAFE_FILE_NAME_PATTERN = Regex("[A-Za-z0-9._-]+")
private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
