package br.com.itzreal.folego.core

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import br.com.itzreal.folego.data.OptimizationStore

object ProtectedApps {

    // Pacotes que nunca podem ser encerrados em nenhum cenário.
    val HARD_SAFETY_BLOCKLIST: Set<String> = setOf(
        "android",
        "com.termux",
        "com.termux.api",
        "br.com.itzreal.folego",
        "moe.shizuku.privileged.api",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.providers.settings",
        "com.android.providers.telephony",
        "com.android.providers.media",
        "com.android.providers.contacts",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.nfc",
        "com.android.bluetooth"
    )

    // Aplicativos centrais da estação de trabalho mantidos protegidos em cada abertura.
    val WORK_ESSENTIALS = setOf(
        "com.termux", "com.termux.api", "moe.shizuku.privileged.api",
        "com.oasisfeng.island", "com.whatsapp", "com.whatsapp.w4b"
    )

    // Padrões de apps essenciais que vêm pré-protegidos na primeira abertura (o usuário pode alterar).
    private val DEFAULT_SAFE_KEYWORDS = listOf(
        "whatsapp",
        "telegram",
        "signal",
        "nubank",
        "nu.production",
        "itau",
        "bradesco",
        "santander",
        "caixa",
        "banco",
        "picpay",
        "mercadopago",
        "inter",
        "c6bank",
        "xp.",
        "neon",
        "pagbank",
        "alarm",
        "clock",
        "deskclock",
        "calendar",
        "dialer",
        "telecom",
        "contacts",
        "messaging",
        "mms",
        "inputmethod",
        "keyboard",
        "gboard",
        "swiftkey",
        "launcher",
        "trebuchet",
        "home",
        "authenticator",
        "authy",
        "bitwarden",
        "1password"
    )

    fun isHardBlocked(packageName: String): Boolean {
        if (packageName in HARD_SAFETY_BLOCKLIST) return true
        val lower = packageName.lowercase()
        return lower.startsWith("com.android.system") ||
            lower.startsWith("com.qualcomm.") ||
            lower.startsWith("com.mediatek.") ||
            lower.startsWith("com.samsung.android.incallui") ||
            lower.startsWith("com.samsung.android.honeyboard")
    }

    fun getDefaultLauncherPackage(context: Context): String? {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolve = context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolve?.activityInfo?.packageName
    }

    fun getOrInitProtected(context: Context, store: OptimizationStore): MutableSet<String> {
        val saved = store.getProtectedPackages()
        val launcher = getDefaultLauncherPackage(context)
        if (saved != null) {
            return saved.toMutableSet().apply {
                addAll(WORK_ESSENTIALS)
                add(context.packageName)
                add("moe.shizuku.privileged.api")
                if (!launcher.isNullOrBlank()) add(launcher)
            }
        }

        val pm = context.packageManager
        val initial = WORK_ESSENTIALS.toMutableSet()
        initial.add(context.packageName)
        initial.add("moe.shizuku.privileged.api")
        if (!launcher.isNullOrBlank()) initial.add(launcher)

        val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        for (app in installed) {
            val pkg = app.packageName
            val lower = pkg.lowercase()
            if (DEFAULT_SAFE_KEYWORDS.any { lower.contains(it) }) {
                initial.add(pkg)
            }
        }
        store.setProtectedPackages(initial)
        return initial
    }

    fun isProtected(packageName: String, userProtected: Set<String>): Boolean {
        return isHardBlocked(packageName) || packageName in userProtected
    }
}
