package dev.plhome

/**
 * Alpine release arithmetic, free of Android so it can be unit tested.
 *
 * An installed rootfs keeps its release branch in its apk repositories (for example
 * `https://…/alpine/v3.24/main`). Upgrading means pointing those lines at the new branch and
 * running `apk update` and `apk upgrade`, which is how Alpine itself documents a release upgrade.
 */
object AlpineReleaseCore {

    /** True when [installed] (such as "3.24.2") is an older release than [target] ("3.25.0"). */
    fun isOlder(installed: String, target: String): Boolean {
        val a = parts(installed) ?: return false
        val b = parts(target) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x < y
        }
        return false
    }

    /** The release branch of a version: "3.25.0" becomes "3.25". Null when it is not numeric. */
    fun branchOf(version: String): String? {
        val p = parts(version) ?: return null
        return if (p.size >= 2) "${p[0]}.${p[1]}" else null
    }

    /**
     * Points every repository line at [branch], keeping its scheme, mirror and `main`/`community`
     * suffix. Comment lines and non-release repositories (such as `edge`) are left alone.
     */
    fun repositoriesFor(text: String, branch: String): String =
        text.lines().joinToString("\n") { line ->
            if (line.trimStart().startsWith("#")) line
            else line.replace(RELEASE_PATH, "/v$branch/")
        }

    /** Repository lines that name a release branch, with the branch they name. */
    fun branchesIn(text: String): List<String> =
        text.lines().filterNot { it.trimStart().startsWith("#") }
            .mapNotNull { RELEASE_PATH.find(it)?.groupValues?.get(1) }
            .distinct()

    private val RELEASE_PATH = Regex("/v(\\d+\\.\\d+)/")

    private fun parts(version: String): List<Int>? {
        val t = version.trim()
        if (t.isEmpty()) return null
        val numbers = t.split('.').map { it.toIntOrNull() ?: return null }
        return numbers
    }
}
