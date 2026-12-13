#!/bin/bash
# Build helper for this machine: sets JDK/Android SDK and forwards the
# egress proxy from the environment to Gradle (no credentials stored in files).
# NOTE: inter-process loopback TCP is blocked in this environment, so Gradle
# must run in-process: --no-daemon plus GRADLE_OPTS exactly matching the
# daemon JVM options Gradle wants (see org.gradle.jvmargs in gradle.properties).
set -e
cd "$(dirname "$0")"
export JAVA_HOME="$HOME/workspace/.tools/jdk21"
export ANDROID_HOME="$HOME/workspace/.tools/android-sdk"
export GRADLE_USER_HOME="$HOME/workspace/.tools/gradle-home"
export PATH="$JAVA_HOME/bin:$PATH"

PROXY_ARGS=()
if [ -n "$https_proxy" ]; then
  eval "$(python3 - <<'PY'
import os, shlex, urllib.parse
u = urllib.parse.urlparse(os.environ.get("https_proxy", ""))
if u.hostname:
    print(f"PROXY_HOST={shlex.quote(u.hostname)}")
    print(f"PROXY_PORT={shlex.quote(str(u.port or 3128))}")
    print(f"PROXY_USER={shlex.quote(urllib.parse.unquote(u.username or ''))}")
    print(f"PROXY_PASS={shlex.quote(urllib.parse.unquote(u.password or ''))}")
PY
)"
  if [ -n "$PROXY_HOST" ]; then
    PROXY_ARGS=(
      "-Dhttps.proxyHost=$PROXY_HOST" "-Dhttps.proxyPort=$PROXY_PORT"
      "-Dhttp.proxyHost=$PROXY_HOST" "-Dhttp.proxyPort=$PROXY_PORT"
      "-Dhttps.proxyUser=$PROXY_USER" "-Dhttps.proxyPassword=$PROXY_PASS"
      "-Dhttp.proxyUser=$PROXY_USER" "-Dhttp.proxyPassword=$PROXY_PASS"
      "-Djdk.http.auth.tunneling.disabledSchemes="
      "-Djdk.http.auth.proxying.disabledSchemes="
      "-Dhttp.nonProxyHosts=localhost|127.0.0.1"
      "-Dhttps.nonProxyHosts=localhost|127.0.0.1"
      "-DsystemProp.https.proxyHost=$PROXY_HOST" "-DsystemProp.https.proxyPort=$PROXY_PORT"
      "-DsystemProp.http.proxyHost=$PROXY_HOST" "-DsystemProp.http.proxyPort=$PROXY_PORT"
      "-DsystemProp.https.proxyUser=$PROXY_USER" "-DsystemProp.https.proxyPassword=$PROXY_PASS"
      "-DsystemProp.http.proxyUser=$PROXY_USER" "-DsystemProp.http.proxyPassword=$PROXY_PASS"
      "-DsystemProp.http.nonProxyHosts=localhost|127.0.0.1"
      "-DsystemProp.https.nonProxyHosts=localhost|127.0.0.1"
    )
  fi
fi

export GRADLE_OPTS="-Xms64m -Xmx2048m -Dfile.encoding=UTF-8"


# Use the locally installed distribution: the wrapper would try to download
# Gradle itself from services.gradle.org, which needs another approval.
exec "$HOME/workspace/.tools/gradle-9.8.1/bin/gradle" --no-daemon "$@"
