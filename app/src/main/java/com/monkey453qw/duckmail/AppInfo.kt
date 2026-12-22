package com.monkey453qw.duckmail

/** Single source of truth for identity, repository links and update endpoints. */
object AppInfo {
    const val VERSION = "1.4.2"
    const val VERSION_CODE = 8
    const val DEVELOPER = "Vishesh"
    const val GITHUB_USER = "Monkey453qw"
    const val REPO = "Monkey453qw/duckmail-android"
    const val REPO_URL = "https://github.com/$REPO"
    const val DEVELOPER_URL = "https://github.com/$GITHUB_USER"
    const val RELEASES_URL = "$REPO_URL/releases"
    const val LATEST_RELEASE_URL = "$REPO_URL/releases/latest"
    const val ISSUES_URL = "$REPO_URL/issues"
    const val LICENSE = "MIT License"
    const val PACKAGE = "com.monkey453qw.duckmail"

    const val VERSION_URL = "$LATEST_RELEASE_URL/download/DuckMail.version"
    const val SHA_URL = "$LATEST_RELEASE_URL/download/DuckMail.apk.sha256"
    const val APK_URL = "$LATEST_RELEASE_URL/download/DuckMail.apk"
}
