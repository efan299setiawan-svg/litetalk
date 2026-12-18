package id.litetalk.app

/**
 * Security boundary for the future Signal Protocol integration.
 *
 * DO NOT implement cryptography here with custom AES/X25519 code.
 * Integrate a pinned, reviewed Signal Protocol library and implement:
 * - identity key pair generation and protected local storage
 * - signed prekeys and one-time prekeys
 * - X3DH/PQXDH session setup as supported by the selected release
 * - Double Ratchet message encryption/decryption
 * - identity-key change detection and safety-number verification
 *
 * Until then, the UI intentionally disables sending messages.
 */
object CryptoStatus {
    const val E2EE_READY: Boolean = false
    const val STATUS: String = "Signal Protocol integration pending"
}
