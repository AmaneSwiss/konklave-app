# syntax=docker/dockerfile:1
# Build environment. Everything that can influence the APK is pinned by its checksum.
FROM eclipse-temurin:21-jdk@sha256:a23dfdaf46f0fed2a5332565fe504fc02cfe0149ca68f6a58722ab96020cf68d

ADD --checksum=sha256:17af98ec1427a1fed9ea278184aba71e53b87eca103655602f9fc64ef11ea4d3 \
    https://dl.google.com/android/repository/platform-37.2_r02.zip /tmp/platform.zip
ADD --checksum=sha256:01af179347cbcd9c208b7f8171f7b21f6dd1d2f85bcd15e88caa51d5d7b86060 \
    https://dl.google.com/android/repository/build-tools_r37_linux.zip /tmp/build-tools.zip

ENV ANDROID_HOME=/opt/android-sdk
RUN mkdir -p $ANDROID_HOME/platforms $ANDROID_HOME/build-tools $ANDROID_HOME/licenses \
    && cd $ANDROID_HOME/platforms && jar xf /tmp/platform.zip \
    && cd $ANDROID_HOME/build-tools && jar xf /tmp/build-tools.zip && mv android-37.0 37.0.0 \
    && find 37.0.0 -maxdepth 1 -type f -exec chmod +x {} + \
    && rm /tmp/*.zip

ENV GRADLE_USER_HOME=/gradle ANDROID_USER_HOME=/tmp/android HOME=/tmp \
    LANG=C.UTF-8 LC_ALL=C.UTF-8 TZ=UTC SOURCE_DATE_EPOCH=0
COPY docker/platform.xml $ANDROID_HOME/platforms/android-37.2/package.xml
COPY docker/build.sh /usr/local/bin/build-apk
RUN chmod 755 /usr/local/bin/build-apk
ENTRYPOINT ["/usr/local/bin/build-apk"]
