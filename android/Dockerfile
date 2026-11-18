# syntax=docker/dockerfile:1

# Compile l'APK Android dans un conteneur isolé (aucun SDK Android ni Android Studio requis sur la machine hôte)
FROM eclipse-temurin:17-jdk AS builder

ENV ANDROID_HOME=/opt/android-sdk \
    DEBIAN_FRONTEND=noninteractive

RUN apt-get update && apt-get install -y --no-install-recommends \
        curl \
        unzip \
        ca-certificates \
    && rm -rf /var/lib/apt/lists/*

# Installation des outils en ligne de commande Android SDK
RUN mkdir -p ${ANDROID_HOME}/cmdline-tools \
    && curl -fsSL https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -o /tmp/cmdtools.zip \
    && unzip -q /tmp/cmdtools.zip -d ${ANDROID_HOME}/cmdline-tools \
    && mv ${ANDROID_HOME}/cmdline-tools/cmdline-tools ${ANDROID_HOME}/cmdline-tools/latest \
    && rm /tmp/cmdtools.zip

ENV PATH="${PATH}:${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools"

RUN yes | sdkmanager --licenses > /dev/null \
    && sdkmanager "platform-tools" "platforms;android-35" "build-tools;35.0.0"

WORKDIR /build

COPY gradle ./gradle
COPY gradlew settings.gradle build.gradle gradle.properties ./
RUN --mount=type=cache,target=/root/.gradle \
    chmod +x ./gradlew && ./gradlew --version

# Clé de debug stable, versionnée dans le dépôt. Sans elle, Gradle génère un
# nouveau ~/.android/debug.keystore à chaque build et l'APK ne peut plus être
# installé par-dessus la version précédente (signatures incompatibles).
COPY debug.keystore /root/.android/debug.keystore

COPY app ./app
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew assembleDebug --no-daemon \
    && mkdir -p /apk \
    && cp app/build/outputs/apk/debug/app-debug.apk /apk/mes-arrets.apk

FROM scratch AS export
COPY --from=builder /apk/mes-arrets.apk /mes-arrets.apk
