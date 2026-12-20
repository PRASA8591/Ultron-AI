package com.example.communication

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.core.ContactMatch
import com.example.core.VerificationStatus
import com.example.phonecontrol.ActionExecutionResult
import java.net.URLEncoder

class CommunicationManager(private val context: Context) {

    private val relationshipAliases = mapOf(
        "අම්මා" to listOf("amma", "mom", "mother", "අම්මා", "අම්ම"),
        "අම්ම" to listOf("amma", "mom", "mother", "අම්මා", "අම්ම"),
        "තාත්තා" to listOf("thaththa", "tatta", "dad", "father", "තාත්තා", "තාත්ත"),
        "තාත්ත" to listOf("thaththa", "tatta", "dad", "father", "තාත්තා", "තාත්ත"),
        "අයියා" to listOf("aiya", "ayya", "brother", "අයියා"),
        "අක්කා" to listOf("akka", "sister", "අක්කා"),
        "මල්ලි" to listOf("malli", "brother", "මල්ලි"),
        "නංගි" to listOf("nangi", "sister", "නංගි"),
    )

    fun hasContactsPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    fun hasCallPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

    fun findContacts(queryName: String, limit: Int = 5): List<ContactMatch> {
        val clean = queryName.trim()
        if (clean.isEmpty()) return emptyList()

        // Direct phone number input
        val digitsOnly = clean.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 7 && digitsOnly.count { it.isDigit() } >= 7) {
            return listOf(ContactMatch(name = clean, phoneNumber = digitsOnly))
        }

        if (!hasContactsPermission()) return emptyList()

        val searchTokens = buildList {
            add(clean.lowercase())
            relationshipAliases[clean.lowercase()]?.let { addAll(it) }
            relationshipAliases.entries.firstOrNull { clean.lowercase().contains(it.key) }?.value?.let {
                addAll(it)
            }
        }.distinct()

        return try {
            val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
            val projection = arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
            )
            val exactMatches = mutableListOf<ContactMatch>()
            val partialMatches = mutableListOf<ContactMatch>()
            val seenNumbers = mutableSetOf<String>()

            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val displayName = cursor.getString(nameIdx).orEmpty().trim()
                    val number = cursor.getString(numIdx).orEmpty().trim()
                    val normalizedKey = number.filter { it.isDigit() }
                    if (displayName.isEmpty() || normalizedKey.isEmpty() || !seenNumbers.add("$displayName|$normalizedKey")) {
                        continue
                    }
                    val lower = displayName.lowercase()
                    if (searchTokens.any { token -> lower == token }) {
                        exactMatches.add(ContactMatch(displayName, number))
                    } else if (searchTokens.any { token -> lower.contains(token) }) {
                        partialMatches.add(ContactMatch(displayName, number))
                    }
                    if (exactMatches.size + partialMatches.size >= limit * 2) break
                }
            }
            (exactMatches + partialMatches).take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun findBestContact(queryName: String): ContactMatch? = findContacts(queryName, limit = 1).firstOrNull()

    fun initiateCall(phoneNumber: String, displayName: String, allowDirectCall: Boolean): ActionExecutionResult {
        val sanitized = phoneNumber.filter { it.isDigit() || it == '+' }
        if (sanitized.isEmpty()) {
            return try {
                val dialIntent = Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(dialIntent)
                ActionExecutionResult(
                    success = true,
                    messageSi = "දුරකථන අංකය සොයාගත නොහැකි වුණා. Dialer තිරය විවෘත කළා.",
                    summary = "Dialer opened (no number)",
                    verification = VerificationStatus.DIALER_OPENED,
                )
            } catch (_: Exception) {
                ActionExecutionResult(
                    success = false,
                    messageSi = "දුරකථන ඇමතුම ආරම්භ කිරීමට නොහැකි වුණා.",
                    verification = VerificationStatus.TASK_FAILED,
                )
            }
        }

        val useDirectCall = allowDirectCall && hasCallPermission()
        val action = if (useDirectCall) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return try {
            val intent = Intent(action, Uri.parse("tel:$sanitized"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            val msg = if (useDirectCall) {
                "$displayName වෙත ඇමතුම ආරම්භ කළා."
            } else {
                "$displayName සඳහා Dialer තිරය විවෘත කළා. ඇමතුම ගැනීමට Call බොත්තම ඔබන්න."
            }
            ActionExecutionResult(
                success = true,
                messageSi = msg,
                summary = if (useDirectCall) "Call initiated: $displayName" else "Dialer opened: $displayName",
                verification = if (useDirectCall) VerificationStatus.CALL_INITIATED else VerificationStatus.DIALER_OPENED,
            )
        } catch (e: Exception) {
            try {
                val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sanitized"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(dial)
                ActionExecutionResult(
                    success = true,
                    messageSi = "$displayName සඳහා Dialer තිරය විවෘත කළා. Call බොත්තම ඔබන්න.",
                    summary = "Dialer opened: $displayName",
                    verification = VerificationStatus.DIALER_OPENED,
                )
            } catch (_: Exception) {
                ActionExecutionResult(
                    success = false,
                    messageSi = "ඇමතුම් සේවාව මෙම උපාංගයේ ලබාගත නොහැක.",
                    verification = VerificationStatus.TASK_FAILED,
                )
            }
        }
    }

    fun prepareWhatsAppMessage(phoneNumber: String, message: String, displayName: String): ActionExecutionResult {
        val encodedText = URLEncoder.encode(message, "UTF-8")
        val normalizedPhone = normalizeSriLankaOrIntlPhone(phoneNumber)

        val pm = context.packageManager
        val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull {
            pm.getLaunchIntentForPackage(it) != null
        } ?: return ActionExecutionResult(
            success = false,
            messageSi = "WhatsApp මෙම දුරකථනයේ Install කර නැහැ.",
            verification = VerificationStatus.TASK_FAILED,
        )

        return try {
            if (normalizedPhone.isNotEmpty()) {
                val url = "https://api.whatsapp.com/send?phone=$normalizedPhone&text=$encodedText"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                    .setPackage(waPkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                ActionExecutionResult(
                    success = true,
                    messageSi = "$displayName සඳහා WhatsApp පණිවිඩය සූදානම් කළා. යවන්න කලින් බලන්න.",
                    summary = "WhatsApp prepared: $displayName",
                    verification = VerificationStatus.MESSAGE_PREPARED,
                )
            } else {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage(waPkg)
                    putExtra(Intent.EXTRA_TEXT, message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(shareIntent)
                ActionExecutionResult(
                    success = true,
                    messageSi = "WhatsApp තුළ පණිවිඩය සූදානම් කළා. සම්බන්ධතාවය තෝරා යවන්න.",
                    summary = "WhatsApp share prepared",
                    verification = VerificationStatus.MESSAGE_PREPARED,
                )
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "WhatsApp පණිවිඩය විවෘත කිරීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    fun prepareSmsMessage(phoneNumber: String, message: String, displayName: String): ActionExecutionResult {
        val sanitized = phoneNumber.filter { it.isDigit() || it == '+' }
        return try {
            val uri = Uri.parse("smsto:${sanitized}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra("sms_body", message)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionExecutionResult(
                success = true,
                messageSi = "$displayName සඳහා SMS පණිවිඩය සූදානම් කළා. යවන්න කලින් බලන්න.",
                summary = "SMS prepared: $displayName",
                verification = VerificationStatus.MESSAGE_PREPARED,
            )
        } catch (e: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "SMS යෙදුම විවෘත කිරීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    private fun normalizeSriLankaOrIntlPhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            raw.trim().startsWith("+") -> digits
            digits.length == 10 && digits.startsWith("0") -> "94" + digits.drop(1)
            else -> digits
        }
    }
}
