package com.ishdemon.ownconfig

import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

const val transformation = "AES/CBC/PKCS5Padding"
private const val ALGORITHM = "AES"

fun decrypt(specKey:String, encryptedText: String): String {
    val appSecKey = specKey.toByteArray(Charsets.UTF_8)
    val (ivHex, encryptedBytesHex) = encryptedText.split(":")
    val iv = ivHex.fromHexToByteArray()
    val encryptedBytes = encryptedBytesHex.fromHexToByteArray()

    val keySpec = SecretKeySpec(appSecKey, ALGORITHM)
    val cipher = Cipher.getInstance(transformation)
    cipher.init(Cipher.DECRYPT_MODE, keySpec, IvParameterSpec(iv))

    val decryptedBytes = cipher.doFinal(encryptedBytes)
    return decryptedBytes.toString(Charsets.UTF_8)
}

private fun String.fromHexToByteArray(): ByteArray {
    val len = length
    val data = ByteArray(len / 2)
    for (i in 0 until len step 2) {
        data[i / 2] =
            ((Character.digit(this[i], 16) shl 4) +
                    Character.digit(this[i + 1], 16)).toByte()
    }
    return data
}
