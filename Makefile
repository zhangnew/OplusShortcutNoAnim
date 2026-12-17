# OplusShortcutNoAnim Makefile

ifneq ($(shell /usr/libexec/java_home -v 17 2>/dev/null),)
  export JAVA_HOME := $(shell /usr/libexec/java_home -v 17 2>/dev/null)
else
  export JAVA_HOME := /usr/lib/jvm/java-17
endif

APKSIGNER := $(shell which apksigner 2>/dev/null || echo $(HOME)/Library/Android/sdk/build-tools/34.0.0/apksigner)
APK_DIR   := app/build/outputs/apk/release
APK_FILE  := $(shell ls $(APK_DIR)/*.apk 2>/dev/null | head -1)

.PHONY: all debug release clean verify install

all: release verify

release:
	./gradlew assembleRelease --offline

debug:
	./gradlew assembleDebug --offline

clean:
	./gradlew clean --offline

verify: release
	@APK_FILE=$$(ls $(APK_DIR)/*.apk 2>/dev/null | head -1); \
	test -n "$$APK_FILE" || (echo "Error: No APK found in $(APK_DIR)" && exit 1); \
	echo "Verifying APK: $$APK_FILE"; \
	unzip -l "$$APK_FILE" | grep -q "META-INF/xposed/java_init.list" && echo "  ✓ java_init.list" || (echo "  ✗ java_init.list MISSING" && exit 1); \
	unzip -l "$$APK_FILE" | grep -q "META-INF/xposed/module.prop" && echo "  ✓ module.prop" || (echo "  ✗ module.prop MISSING" && exit 1); \
	unzip -l "$$APK_FILE" | grep -q "META-INF/xposed/scope.list" && echo "  ✓ scope.list" || (echo "  ✗ scope.list MISSING" && exit 1); \
	$(APKSIGNER) verify --verbose --print-certs "$$APK_FILE"; \
	echo "All checks passed ✓"

install: release
	@test -n "$(APK_FILE)" || (echo "Error: No APK found" && exit 1)
	adb install -r $(APK_FILE)
