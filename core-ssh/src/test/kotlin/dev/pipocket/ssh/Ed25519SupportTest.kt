package dev.pipocket.ssh

import com.jcraft.jsch.JSch
import com.jcraft.jsch.KeyPair
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files

class Ed25519SupportTest {

    @Test
    fun bcEd25519SignVerifyAndOpenSshLoad() {
        // 1. Verify Bouncy Castle lightweight Ed25519 keygen + sign + wire-format verify
        // (This is the exact code path JSch takes on Android where JavaVersion.getVersion() == 8.)
        val keyGen = com.jcraft.jsch.bc.KeyPairGenEdDSA()
        keyGen.init("Ed25519", 32)

        val signer = com.jcraft.jsch.bc.SignatureEd25519()
        signer.init()
        signer.setPrvKey(keyGen.prv)
        val message = "pi-pocket-ssh-ed25519-test".toByteArray(StandardCharsets.UTF_8)
        signer.update(message)
        val rawSig = signer.sign()
        assertEquals(64, rawSig.size)

        val algBytes = "ssh-ed25519".toByteArray(StandardCharsets.UTF_8)
        val wireOut = ByteArrayOutputStream()
        DataOutputStream(wireOut).use { dos ->
            dos.writeInt(algBytes.size)
            dos.write(algBytes)
            dos.writeInt(rawSig.size)
            dos.write(rawSig)
        }
        val wireSig = wireOut.toByteArray()

        val verifier = com.jcraft.jsch.bc.SignatureEd25519()
        verifier.init()
        verifier.setPubKey(keyGen.pub)
        verifier.update(message)
        assertTrue("Expected BouncyCastle Ed25519 signature to verify", verifier.verify(wireSig))

        // 2. Verify JSch can load a real OpenSSH Ed25519 private key via the bc.* path
        val tmpDir = Files.createTempDirectory("pi-pocket-ed25519-test").toFile()
        try {
            val keyFile = File(tmpDir, "id_ed25519")
            val proc = ProcessBuilder(
                "ssh-keygen", "-t", "ed25519", "-N", "", "-f", keyFile.absolutePath, "-q",
            ).start()
            assertEquals("ssh-keygen should succeed", 0, proc.waitFor())

            val keyBytes = keyFile.readBytes()
            val jsch = JSch()
            val kp = KeyPair.load(jsch, keyBytes, null)
            assertEquals("ssh-ed25519", kp.keyTypeString)

            jsch.addIdentity("test-ed25519", keyBytes, null, null)
            val identities = jsch.identityRepository.identities
            assertEquals(1, identities.size)
            val id = identities[0] as com.jcraft.jsch.Identity
            assertEquals("ssh-ed25519", id.algName)
            assertTrue(id.getSignature(message).isNotEmpty())
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
