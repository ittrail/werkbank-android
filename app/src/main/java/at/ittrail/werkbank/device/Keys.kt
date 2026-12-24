package at.ittrail.werkbank.device

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.security.keystore.UserNotAuthenticatedException
import at.ittrail.werkbank.kern.Identity
import at.ittrail.werkbank.kern.KeyException
import at.ittrail.werkbank.kern.Vault
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val STORE = "AndroidKeyStore"
private const val ID = "werkbank-ausweis"
private const val WRAP = "werkbank-ablage"
private fun keystore(): KeyStore = KeyStore.getInstance(STORE).apply { load(null) }

/** StrongBox ist ein eigener Baustein im Gerät. Fehlt er oder weist er ab, bewahrt die geschützte Umgebung des Prozessors den Schlüssel auf. */
private fun <T> strongest(ctx: Context, make: (Boolean) -> T): T {
  if (ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)) try { return make(true) } catch (_: StrongBoxUnavailableException) { } catch (_: java.security.ProviderException) { }
  return make(false)
}

/** Übersetzt, was der Schlüsselspeicher sagt, in das, was der Kern unterscheidet. Nie mit Einzelheiten: Der Text könnte in einem Protokoll landen. */
private inline fun <T> guarded(run: () -> T): T = try { run() } catch (e: KeyException) { throw e } catch (_: UserNotAuthenticatedException) { throw KeyException.Locked() } catch (_: KeyPermanentlyInvalidatedException) { throw KeyException.Lost() }
  catch (e: GeneralSecurityException) { throw KeyException.Other(e.javaClass.simpleName) } catch (e: java.security.ProviderException) { throw KeyException.Other(e.javaClass.simpleName) } catch (e: java.io.IOException) { throw KeyException.Other(e.javaClass.simpleName) }

/**
 * Der Ausweis dieses Geräts gegenüber den PCs. Der private Schlüssel entsteht im Sicherheitsspeicher und verlässt ihn nie. Er verlangt kein Entsperren:
 * Mit „Im Hintergrund verbunden bleiben“ muss sich die App auch bei gesperrtem Bildschirm neu ausweisen können.
 */
class KeystoreIdentity(private val ctx: Context) : Identity {
  @Synchronized override fun publicKey(): ByteArray = guarded {
    keystore().getCertificate(ID)?.publicKey?.encoded ?: strongest(ctx) { strong ->
      KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, STORE).apply {
        initialize(KeyGenParameterSpec.Builder(ID, KeyProperties.PURPOSE_SIGN).setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1")).setDigests(KeyProperties.DIGEST_SHA256).setIsStrongBoxBacked(strong).build())
      }.generateKeyPair().public.encoded
    }
  }
  override fun sign(data: ByteArray): ByteArray = guarded {
    val key = keystore().getKey(ID, null) as? PrivateKey ?: throw KeyException.Lost()
    Signature.getInstance("SHA256withECDSA").run { initSign(key); update(data); sign() }
  }
}

/** Verschlüsselt, was die App selbst ablegt, mit einem Schlüssel, der das Gerät nicht verlassen kann. */
class Seal(private val ctx: Context) {
  @Synchronized private fun key(create: Boolean): SecretKey? = keystore().getKey(WRAP, null) as? SecretKey ?: if (!create) null else strongest(ctx) { strong ->
    KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
      init(KeyGenParameterSpec.Builder(WRAP, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).setIsStrongBoxBacked(strong).build())
    }.generateKey()
  }
  fun close(plain: ByteArray): ByteArray = guarded { Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.ENCRYPT_MODE, key(true)); iv + doFinal(plain) } }
  fun open(sealed: ByteArray): ByteArray = guarded {
    if (sealed.size < 28) throw KeyException.Lost()
    val k = key(false) ?: throw KeyException.Lost()
    try { Cipher.getInstance("AES/GCM/NoPadding").run { init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, sealed, 0, 12)); doFinal(sealed, 12, sealed.size - 12) } } catch (_: AEADBadTagException) { throw KeyException.Lost() }
  }
}

/** Der Schlüssel des Kerns für Kopplungen und den letzten Stand: 32 zufällige Byte, verschlossen neben den Daten. */
class KeystoreVault(ctx: Context, private val seal: Seal) : Vault {
  private val file = File(ctx.noBackupFilesDir, "schluessel")
  @Synchronized override fun cacheKey(): ByteArray = guarded {
    if (file.exists()) seal.open(file.readBytes())
    else ByteArray(32).also { SecureRandom().nextBytes(it); file.replace(seal.close(it)) }
  }
}

/** Erst fertig schreiben, dann austauschen: Bricht es ab, bleibt das Alte */
fun File.replace(bytes: ByteArray) { val t = File(parentFile, "$name.neu"); t.outputStream().use { it.write(bytes); it.fd.sync() }; if (!t.renameTo(this)) throw java.io.IOException("rename") }

/** Alles vergessen: Ausweis, Schlüssel und Daten. Der Weg zurück, wenn der Sicherheitsspeicher nichts mehr hergibt. */
fun forgetAll(ctx: Context) {
  keystore().run { for (a in listOf(ID, WRAP)) if (containsAlias(a)) deleteEntry(a) }
  ctx.noBackupFilesDir.listFiles()?.forEach { it.deleteRecursively() }
}
