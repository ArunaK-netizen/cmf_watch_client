package com.cmfwatch.companion.update

/**
 * Parses GitHub release tags (e.g. `v1.1.0-build.5` or `v1.2.0`) and decides whether a release
 * is newer than the currently running APK without update loops.
 */
object ReleaseVersion {

    data class Parsed(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val buildNumber: Int
    ) : Comparable<Parsed> {
        override fun compareTo(other: Parsed): Int {
            compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch }, { it.buildNumber })
                .let { return it }
        }
    }

    private val SEMVER_REGEX = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:[-+]build\.(\d+)|[+-](\d+))?""")

    fun parse(versionOrTag: String, ciBuildOverride: Int = 0): Parsed? {
        val m = SEMVER_REGEX.find(versionOrTag.trim()) ?: return null
        val major = m.groupValues[1].toIntOrNull() ?: return null
        val minor = m.groupValues[2].toIntOrNull() ?: return null
        val patch = m.groupValues[3].toIntOrNull() ?: return null
        val parsedBuild = m.groupValues[4].toIntOrNull() ?: m.groupValues[5].toIntOrNull() ?: 0
        return Parsed(
            major = major,
            minor = minor,
            patch = patch,
            buildNumber = maxOf(parsedBuild, ciBuildOverride)
        )
    }

    /**
     * Returns true when [remoteTag] should prompt an update over ([currentVersionName], [currentCiBuild]).
     * - Any strictly newer semantic version (`major.minor.patch`) updates.
     * - For equal semantic version, updates when CI build number advances (`currentCiBuild > 0`
     *   and `remoteBuild > currentCiBuild`, or [includeLocalToCi] on manual update checks).
     */
    fun isUpdateAvailable(
        remoteTag: String,
        currentVersionName: String,
        currentCiBuild: Int,
        includeLocalToCi: Boolean = false
    ): Boolean {
        val remote = parse(remoteTag) ?: return false
        val current = parse(currentVersionName, ciBuildOverride = currentCiBuild) ?: return false
        val semverCmp = compareValuesBy(remote, current, { it.major }, { it.minor }, { it.patch })
        if (semverCmp != 0) return semverCmp > 0
        if (currentCiBuild <= 0 && !includeLocalToCi) return false
        return remote.buildNumber > current.buildNumber
    }
}
