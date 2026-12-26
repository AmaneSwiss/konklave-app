#!/bin/bash
# Runs inside the build container. Builds from a clean copy of the project, so neither
# leftovers nor the location of the checkout can influence the APK.
set -euo pipefail
shopt -s inherit_errexit # also stop at errors inside $(...)

usage() {
    cat <<'HELP'
Aufruf: docker compose run --rm <Ziel>

  build    baut die signierte APK nach dist/ und zeigt ihre SHA-256
  verify   baut zweimal von Null und prüft, ob beide APKs binärgleich sind
  test     Unit-Tests und Lint
  pin      schreibt die Prüfsummen neu, nötig nach geänderten Abhängigkeiten
HELP
}

PROJECT=/project
OWNER=$(stat -c %u:%g "$PROJECT")

copy_sources() {
    /bin/rm -rf "$1"
    mkdir -p "$1"
    tar -C "$PROJECT" --exclude=./.git --exclude=./.gradle --exclude=./.kotlin --exclude=./.idea \
        --exclude=./build --exclude=./app/build --exclude=./dist --exclude=./local.properties -cf - . |
        tar -C "$1" -xf -
}

gradle_in() {
    local dir=$1
    shift
    (cd "$dir" && sh ./gradlew --console=plain --no-build-cache "$@")
}

create_keystore() {
    [ -f "$PROJECT/keystore/keystore.properties" ] && return
    mkdir -p "$PROJECT/keystore"
    local password
    password=$(od -An -N24 -tx1 /dev/urandom | tr -d ' \n')
    KEYSTORE_PASSWORD=$password keytool -genkeypair -keystore "$PROJECT/keystore/release.p12" -storetype PKCS12 \
        -storepass:env KEYSTORE_PASSWORD -alias konklave -keyalg RSA -keysize 4096 \
        -validity 18250 -dname "CN=Konklave" 2>/dev/null
    printf 'storeFile=release.p12\nkeyAlias=konklave\npassword=%s\n' "$password" \
        >"$PROJECT/keystore/keystore.properties"
    chmod 700 "$PROJECT/keystore"
    chmod 600 "$PROJECT"/keystore/*
    chown -R "$OWNER" "$PROJECT/keystore"
    echo "Neuer Signaturschlüssel in keystore/ angelegt. Bitte sichern: Ohne ihn sind weder"
    echo "Updates der installierten App noch binärgleiche APKs möglich."
}

# Builds in the given directory and prints the path of the APK.
build_in() {
    copy_sources "$1"
    gradle_in "$1" :app:assembleRelease >&2
    echo "$1/app/build/outputs/apk/release/app-release.apk"
}

case "${1:-build}" in
build)
    create_keystore
    apk=$(build_in /tmp/build)
    version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' "$PROJECT/app/build.gradle.kts")
    mkdir -p "$PROJECT/dist"
    target="konklave-$version.apk"
    /bin/cp -f "$apk" "$PROJECT/dist/$target"
    (cd "$PROJECT/dist" && sha256sum "$target" | tee "$target.sha256")
    chown -R "$OWNER" "$PROJECT/dist"
    ;;
verify)
    create_keystore
    first=$(build_in /tmp/build)
    # Another path, time zone and language must not change a single byte.
    second=$(TZ=Pacific/Auckland LANG=C LC_ALL=C build_in /tmp/other/place)
    sha256sum "$first" "$second"
    if cmp "$first" "$second"; then
        echo "Binärgleich."
    else
        echo "Die APKs unterscheiden sich." >&2
        exit 1
    fi
    ;;
test)
    copy_sources /tmp/build
    gradle_in /tmp/build :app:testDebugUnitTest :app:lintRelease
    ;;
pin)
    copy_sources /tmp/build
    /bin/rm -f /tmp/build/gradle/verification-metadata.xml
    # Gradle leaves out files that it already has in its cache, so start with an empty one.
    GRADLE_USER_HOME=/tmp/gradle gradle_in /tmp/build --write-verification-metadata sha256 \
        :app:assembleRelease :app:assembleDebug :app:testDebugUnitTest :app:lintRelease
    /bin/cp -f /tmp/build/gradle/verification-metadata.xml "$PROJECT/gradle/"
    chown "$OWNER" "$PROJECT/gradle/verification-metadata.xml"
    ;;
*)
    usage
    exit 2
    ;;
esac
