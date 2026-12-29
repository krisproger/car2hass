#!/bin/bash
set -euo pipefail

PROJECT=$(cd "$(dirname "$0")" && pwd)
SRC="$PROJECT/app/src/main/java"
TEST="$PROJECT/app/src/test/java"
OUT="$PROJECT/build/test-classes"

SDK=${ANDROID_HOME:-/opt/AndroidStudio/Android/sdk}
ANDROID_JAR=$SDK/platforms/android-35/android.jar
# org.json is needed by the JSON-model tests. Resolve it robustly: fixed gradle
# cache path first (local dev), then search the cache, then download from Maven
# Central (CI runners have no gradle cache at this point).
JSON_JAR=${JSON_JAR:-$HOME/.gradle/caches/modules-2/files-2.1/org.json/json/20180813/8566b2b0391d9d4479ea225645c6ed47ef17fe41/json-20180813.jar}
if [ ! -f "$JSON_JAR" ] && [ -d "$HOME/.gradle" ]; then
    FOUND=$(find "$HOME/.gradle" -path "*org.json/json*" -name "json-*.jar" 2>/dev/null | head -1 || true)
    if [ -n "$FOUND" ]; then
        JSON_JAR="$FOUND"
    fi
fi
if [ ! -f "$JSON_JAR" ]; then
    mkdir -p "$PROJECT/build/libs"
    JSON_JAR="$PROJECT/build/libs/json-20180813.jar"
    if [ ! -f "$JSON_JAR" ]; then
        echo "Downloading org.json jar (Maven Central) -> $JSON_JAR" >&2
        curl -fsSL -o "$JSON_JAR" "https://repo1.maven.org/maven2/org/json/json/20180813/json-20180813.jar" \
            || { echo "ERROR: org.json download failed" >&2; exit 1; }
    fi
fi
if [ ! -f "$JSON_JAR" ]; then
    echo "ERROR: org.json jar not found and download failed" >&2
    exit 1
fi
if [ ! -f "$ANDROID_JAR" ]; then
    echo "ERROR: android.jar not found at $ANDROID_JAR" >&2
    echo "Set ANDROID_HOME to a valid Android SDK path." >&2
    exit 1
fi

rm -rf "$OUT"
mkdir -p "$OUT"

echo "=== Compiling project log buffer ==="
javac -d "$OUT" -classpath "$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/LogLimits.java" "$SRC/com/car2hass/LogBuffer.java"

echo "=== Compiling SignalTranslator ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/SignalTranslator.java"

echo "=== Compiling tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/SignalTranslatorTest.java"

echo "=== Compiling ELM327 session (pure Java) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/Elm327Parser.java" \
  "$SRC/com/car2hass/vehicle/obd/Elm327Io.java" \
  "$SRC/com/car2hass/vehicle/obd/ObdSession.java" \
  "$SRC/com/car2hass/vehicle/obd/Elm327Session.java"

echo "=== Compiling Elm327SessionTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/Elm327SessionTest.java"

echo "=== Compiling Elm327IoTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/Elm327IoTest.java"

echo "=== Overriding with test-only LogBuffer stub ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/LogBuffer.java"

echo "=== Compiling NetSafety ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/NetSafety.java"

echo "=== Compiling NetSafetyTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/NetSafetyTest.java"

echo "=== Compiling DiplusApi ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/DiplusApi.java"

echo "=== Compiling DiplusApiTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/DiplusApiTest.java"

echo "=== Compiling DiplusUnavailableException ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/DiplusUnavailableException.java"

echo "=== Compiling DiplusErrorClassifier ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/DiplusErrorClassifier.java"

echo "=== Compiling UnsupportedRecoveryGate ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/UnsupportedRecoveryGate.java"

echo "=== Compiling classifier/recovery tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/DiplusErrorClassifierTest.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/UnsupportedRecoveryGateTest.java"

echo "=== Compiling DashboardLogic ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/DashboardLogic.java"

echo "=== Compiling DashboardLogicTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/DashboardLogicTest.java"

echo "=== Compiling RuleOperator ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/rules/RuleOperator.java"

echo "=== Compiling JSON model classes (no Android dep) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/rules/LogicalOperator.java" \
  "$SRC/com/car2hass/rules/RuleCondition.java" \
  "$SRC/com/car2hass/rules/RuleAction.java" \
  "$SRC/com/car2hass/rules/Rule.java"

echo "=== Compiling RuleDescribe (pure) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/rules/RuleDescribe.java"

echo "=== Compiling RuleDescribeTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/rules/RuleDescribeTest.java"

echo "=== Compiling RuleEvaluator ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/rules/RuleEvaluator.java"

echo "=== Compiling RuleEdgeLogic ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/rules/RuleEdgeLogic.java"

echo "=== Compiling RuleEdgeLogicTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/rules/RuleEdgeLogicTest.java"

echo "=== Compiling RuleStalenessTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/rules/RuleStalenessTest.java"

echo "=== Compiling RuleTriggerLogic (per-condition trigger state) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/rules/RuleTriggerLogic.java"

echo "=== Compiling RuleTriggerLogicTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/rules/RuleTriggerLogicTest.java"

echo "=== Compiling RuleTestEvaluationTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/rules/RuleTestEvaluationTest.java"

echo "=== Compiling RuleConnectorEditorTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/rules/RuleConnectorEditorTest.java"

echo "=== Compiling AntiLoopGuard ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/rules/AntiLoopGuard.java"

echo "=== Compiling rules tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/RuleOperatorTest.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/RuleEvaluatorTest.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/AntiLoopGuardTest.java"

echo "=== Compiling new model tests ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/rules/NewModelTest.java" \
  "$TEST/com/car2hass/rules/RuleMigrationTest.java"

echo "=== Compiling SensorValueHistory ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/SensorValueHistory.java"

echo "=== Compiling SensorValueHistoryTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/SensorValueHistoryTest.java"

echo "=== Compiling GeofenceZone (JSON model, no Android dep) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/GeofenceZone.java"

echo "=== Compiling GeofenceZoneTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/GeofenceZoneTest.java"

echo "=== Compiling GeofenceRowText (pure row-format helper, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/GeofenceRowText.java"

echo "=== Compiling GeofenceRowTextTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/GeofenceRowTextTest.java"

echo "=== Compiling PresetIconResolver ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/PresetIconResolver.java"

echo "=== Compiling PresetIconResolverTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/PresetIconResolverTest.java"

echo "=== Compiling LogDedup (export-log dedup, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/LogDedup.java"

echo "=== Compiling LogDedupTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/LogDedupTest.java"

echo "=== Compiling log store core (pure, no Android dep) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$SRC/com/car2hass/LogRecord.java" \
  "$SRC/com/car2hass/CrashRecord.java" \
  "$SRC/com/car2hass/LogFlags.java" \
  "$SRC/com/car2hass/LogSink.java" \
  "$SRC/com/car2hass/LogBatchBuffer.java" \
  "$SRC/com/car2hass/LogRecordStore.java" \
  "$SRC/com/car2hass/GzipCodec.java" \
  "$SRC/com/car2hass/LogUploadPayload.java" \
  "$SRC/com/car2hass/LogRetention.java" \
  "$SRC/com/car2hass/DownloadsCleanup.java" \
  "$SRC/com/car2hass/LogUploadPolicy.java" \
  "$SRC/com/car2hass/LogUploadGate.java" \
  "$SRC/com/car2hass/LogTimestamp.java" \
  "$SRC/com/car2hass/LogPreamble.java"

echo "=== Compiling log payload codec + coordinator (org.json) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/LogPayloadCodec.java" \
  "$SRC/com/car2hass/LogUploadCoordinator.java" \
  "$SRC/com/car2hass/HaResponse.java" \
  "$SRC/com/car2hass/CloudResponse.java"

echo "=== Compiling log payload codec test ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/LogStoreTest.java" \
  "$TEST/com/car2hass/LogPayloadCodecTest.java" \
  "$TEST/com/car2hass/LogUploadMessageTest.java" \
  "$TEST/com/car2hass/TelemetryResponseTest.java"

echo "=== Compiling log store core tests ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/LogBatchBufferTest.java" \
  "$TEST/com/car2hass/LogStoreTest.java" \
  "$TEST/com/car2hass/GzipCodecTest.java" \
  "$TEST/com/car2hass/DownloadsCleanupTest.java" \
  "$TEST/com/car2hass/LogUploadPolicyTest.java"

echo "=== Running log store core tests ==="
java -cp "$OUT" com.car2hass.LogBatchBufferTest
java -cp "$OUT" com.car2hass.LogStoreTest
java -cp "$OUT:$JSON_JAR" com.car2hass.GzipCodecTest
java -cp "$OUT:$JSON_JAR" com.car2hass.LogPayloadCodecTest
java -cp "$OUT:$JSON_JAR" com.car2hass.LogUploadMessageTest
java -cp "$OUT:$JSON_JAR" com.car2hass.TelemetryResponseTest
java -cp "$OUT" com.car2hass.DownloadsCleanupTest
java -cp "$OUT" com.car2hass.LogUploadPolicyTest

echo "=== Compiling PresetParamValues (JSON model, no Android dep) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/PresetParamValues.java"

echo "=== Compiling PresetParamValuesTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/PresetParamValuesTest.java"

echo "=== Compiling SendHistoryCore (pure JSON) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/SendHistoryCore.java"

echo "=== Compiling SendHistoryCoreTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/SendHistoryCoreTest.java"

echo "=== Compiling CloudBatchBuffer (pure JSON) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/CloudBatchBuffer.java"

echo "=== Compiling CloudBatchBufferTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/CloudBatchBufferTest.java"

echo "=== Compiling CloudQueuePolicy (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/CloudQueuePolicy.java"

echo "=== Compiling CloudQueuePolicyTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/CloudQueuePolicyTest.java"

echo "=== Compiling CloudSyncDecision (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/CloudSyncDecision.java"

echo "=== Compiling CloudSyncDecisionTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/CloudSyncDecisionTest.java"

echo "=== Compiling CloudSettingsJson (pure, org.json) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/CloudSettingsJson.java"

echo "=== Compiling CloudSettingsJsonTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/CloudSettingsJsonTest.java"

echo "=== Compiling ProbeUploadPolicy (pure) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/ProbeUploadPolicy.java"

echo "=== Compiling ProbeUploadDecisionTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/ProbeUploadDecisionTest.java"

echo "=== Compiling LogUploadPolicy (pure) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/LogRecord.java" "$SRC/com/car2hass/LogUploadPolicy.java"

echo "=== Compiling LogUploadDecisionTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/LogUploadDecisionTest.java"

echo "=== Compiling DiPlusHealth (pure) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/DiPlusHealth.java"

echo "=== Compiling SignalCanonicalizer (pure) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/SignalCanonicalizer.java"

echo "=== Compiling SignalCanonicalizerTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/SignalCanonicalizerTest.java"

echo "=== Compiling DiPlusHealthTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/DiPlusHealthTest.java"

echo "=== Compiling QueueIndicator (pure) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/QueueIndicator.java"

echo "=== Compiling QueueIndicatorTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/QueueIndicatorTest.java"

echo "=== Compiling TelemetryAge (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/TelemetryAge.java"

echo "=== Compiling TelemetryAgeTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/TelemetryAgeTest.java"

echo "=== Compiling UiRefreshThrottle (pure) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/UiRefreshThrottle.java"

echo "=== Compiling UiRefreshThrottleTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/UiRefreshThrottleTest.java"

echo "=== Compiling PhoneSensors (pure, no Android dep) ==="
javac -d "$OUT" -classpath "$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/PhoneSensors.java"

echo "=== Compiling PhoneSensorsTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/PhoneSensorsTest.java"

echo "=== Compiling TelemetryGroups (pure) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/CANDataItem.java" "$SRC/com/car2hass/TelemetryGroups.java"

echo "=== Compiling TelemetryGroupsTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/TelemetryGroupsTest.java"

echo "=== Compiling channel worker registry (pure, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/WorkerRetryPolicy.java" \
  "$SRC/com/car2hass/vehicle/ChannelWorkerStatus.java" \
  "$SRC/com/car2hass/vehicle/ChannelWorker.java" \
  "$SRC/com/car2hass/vehicle/WorkerFactory.java" \
  "$SRC/com/car2hass/vehicle/ChannelWorkerRegistry.java"

echo "=== Compiling channel worker registry tests ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/WorkerRetryPolicyTest.java" \
  "$TEST/com/car2hass/vehicle/ChannelWorkerRegistryTest.java" \
  "$TEST/com/car2hass/vehicle/ChannelWorkerStatusTest.java"

echo "=== Compiling SentinelDecoder ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/SentinelDecoder.java"

echo "=== Compiling ParamDecoder ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/ParamDecoder.java"

echo "=== Compiling decoder tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/SentinelDecoderTest.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/ParamDecoderTest.java"

echo "=== Compiling NativeSignalMap ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/NativeSignalMap.java"

echo "=== Compiling NativeSignalMapTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/NativeSignalMapTest.java"

echo "=== Compiling NativeCommandBuilder ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/NativeCommandBuilder.java"

echo "=== Compiling NativeOutputParser ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/NativeOutputParser.java"

echo "=== Compiling builder/parser tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/NativeCommandBuilderTest.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/NativeOutputParserTest.java"

echo "=== Compiling NativeSyncGate (pure Java, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/NativeSyncGate.java"

echo "=== Compiling NativeSyncGateTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/NativeSyncGateTest.java"

echo "=== Compiling CANDataItem ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/CANDataItem.java"

echo "=== Compiling NativeReader ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/NativeReader.java"

echo "=== Compiling NativeReaderTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/NativeReaderTest.java"

echo "=== Compiling NativeCommandWriter ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/NativeCommandWriter.java"

echo "=== Compiling NativeCommandWriterTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/NativeCommandWriterTest.java"

echo "=== Compiling SensorCommandMapTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/SensorCommandMapTest.java"

echo "=== Compiling test-only R stub ==="
javac -d "$OUT" -classpath "$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/R.java"

echo "=== Compiling CommandRegistry (with R stub) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/CommandRegistry.java"

echo "=== Compiling NativeCommandMap ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/NativeCommandMap.java"

echo "=== Compiling NativeCommandMapTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/NativeCommandMapTest.java"

echo "=== Compiling CommandWriter (with R stub + CommandRegistry) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/CommandWriter.java"

echo "=== Compiling TestUtil ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/TestUtil.java"

echo "=== Compiling CommandWriter tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/CommandWriterTest.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/CommandWriterFallbackTest.java"

echo "=== Compiling LocationPolicy (pure, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/LocationPolicy.java"

echo "=== Compiling LocationPolicyTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/LocationPolicyTest.java"

echo "=== Compiling VoyahReadPolicy (pure, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/VoyahReadPolicy.java"

echo "=== Compiling VoyahReadPolicyTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/VoyahReadPolicyTest.java"

echo "=== Compiling VoyahValueDecoder (pure, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/VoyahValueDecoder.java"

echo "=== Compiling VoyahValueDecoderTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/VoyahValueDecoderTest.java"

echo "=== Compiling VoyahDirectCodec (pure, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/VoyahDirectCodec.java"

echo "=== Compiling VoyahDirectCodecTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/VoyahDirectCodecTest.java"

echo "=== Compiling VoyahIdentity (pure, no Android dep) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/VoyahIdentity.java"

echo "=== Compiling VoyahIdentityTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/VoyahIdentityTest.java"

echo "=== Compiling VehicleProfile ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/VehicleProducer.java" "$SRC/com/car2hass/vehicle/VehicleProfile.java"

echo "=== Compiling VehicleProfileTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/VehicleProfileTest.java"

echo "=== Compiling ChannelResult ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/ChannelPriority.java" "$SRC/com/car2hass/vehicle/ChannelIds.java" "$SRC/com/car2hass/vehicle/ValueStore.java" "$SRC/com/car2hass/vehicle/ChannelResult.java" "$SRC/com/car2hass/vehicle/DataChannel.java"

echo "=== Compiling FirstRunFlow ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/FirstRunFlow.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/FirstRunFlowTest.java"

echo "=== Compiling UploadRetryPolicy ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/UploadRetryPolicy.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/UploadRetryPolicyTest.java"

echo "=== Compiling HaAddress ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/HaAddress.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/HaAddressTest.java"

echo "=== Compiling HaEndpointConfig ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/HaEndpointConfig.java" "$SRC/com/car2hass/EndpointMigration.java"
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/HaEndpointConfigTest.java" "$TEST/com/car2hass/EndpointMigrationTest.java"

echo "=== Compiling IntegrationInfo ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/AppConfig.java" "$SRC/com/car2hass/IntegrationInfo.java"
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/IntegrationInfoTest.java"

echo "=== Compiling CommandPollClassifier ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/CommandPollClassifier.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/CommandPollClassifierTest.java"

echo "=== Compiling HaWorkerPolicy ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/HaWorkerPolicy.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/HaWorkerPolicyTest.java"

echo "=== Compiling EndpointRouter ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/HaEndpointConfig.java" "$SRC/com/car2hass/EndpointRouter.java"
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/EndpointRouterTest.java"

echo "=== Compiling HaCommandUrls ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/HaAddress.java" "$SRC/com/car2hass/HaEndpointConfig.java" "$SRC/com/car2hass/HaCommandUrls.java"
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/HaCommandUrlsTest.java"

echo "=== Compiling CloudSettingsPayloadMulti ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/CloudSettingsPayloadMultiTest.java"

echo "=== Compiling HaPayloadJson ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/HassClient.java" "$SRC/com/car2hass/DeltaSnapshotBuilder.java" "$SRC/com/car2hass/HaPayloadJson.java"
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/HaPayloadJsonTest.java"

echo "=== Compiling ProbeSchedulePolicy ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/ProbeSchedulePolicy.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/ProbeSchedulePolicyTest.java"

echo "=== Compiling ResearchChannelPolicy ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/ResearchChannelPolicy.java"
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ResearchChannelPolicyTest.java"

echo "=== Compiling ChannelResultTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ChannelResultTest.java"

echo "=== Compiling ChannelPriorityTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ChannelPriorityTest.java"

echo "=== Compiling ChannelIdsTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ChannelIdsTest.java"

echo "=== Compiling DerivedAggregates (pure, no Android dep) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$SRC/com/car2hass/DerivedAggregates.java"

echo "=== Compiling DerivedAggregatesTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/DerivedAggregatesTest.java"

echo "=== Compiling test-only BuildConfig stub ==="
javac -d "$OUT" -classpath "$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/BuildConfig.java"

echo "=== Compiling Phase-2 probe engine (pure classes) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/CANDataItem.java" \
  "$SRC/com/car2hass/AppInfo.java" \
  "$SRC/com/car2hass/vehicle/DataChannel.java" \
  "$SRC/com/car2hass/vehicle/ChannelResult.java" \
  "$SRC/com/car2hass/vehicle/VehicleProducer.java" \
  "$SRC/com/car2hass/vehicle/VehicleProfile.java" \
  "$SRC/com/car2hass/vehicle/RegistryStore.java" \
  "$SRC/com/car2hass/vehicle/ProbeResult.java" \
  "$SRC/com/car2hass/vehicle/ValueStore.java" \
  "$SRC/com/car2hass/vehicle/ProfileScorer.java" \
  "$SRC/com/car2hass/vehicle/BrandSelector.java" \
  "$SRC/com/car2hass/vehicle/CommandProber.java" \
  "$SRC/com/car2hass/vehicle/ProbeReport.java" \
  "$SRC/com/car2hass/vehicle/ReportPrivacyFilter.java" \
  "$SRC/com/car2hass/vehicle/DeviceAnon.java" \
  "$SRC/com/car2hass/vehicle/VehicleResearch.java"

echo "=== Compiling ChannelGate (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/ChannelGate.java"

echo "=== Compiling ChannelGateTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ChannelGateTest.java"

echo "=== Compiling CommandVisibility (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/CommandVisibility.java"

echo "=== Compiling CommandVisibilityTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/CommandVisibilityTest.java"

echo "=== Compiling ChannelAvailability (org.json) ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/ChannelAvailability.java"

echo "=== Compiling ChannelAvailabilityTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ChannelAvailabilityTest.java"

echo "=== Compiling MethodRegistry (org.json) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/MethodRegistry.java"

echo "=== Compiling MethodRegistryTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/MethodRegistryTest.java"

echo "=== Compiling MethodProbeCore (org.json) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/MethodProbeCore.java"

echo "=== Compiling MethodProbeCoreTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/MethodProbeCoreTest.java"

echo "=== Compiling VoyahChannel + direct/identity (Android deps) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/VoyahChannel.java" \
  "$SRC/com/car2hass/vehicle/VoyahDirectReader.java" \
  "$SRC/com/car2hass/vehicle/VoyahIdentityProbe.java"

echo "=== Compiling MethodProber (org.json + VoyahChannel) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$SRC/com/car2hass/vehicle/MethodProber.java"

echo "=== Compiling MethodProberTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/MethodProberTest.java"

echo "=== Compiling Phase-3 source manager (pure classes) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/CANDataItem.java" \
  "$SRC/com/car2hass/vehicle/RegistryStore.java" \
  "$SRC/com/car2hass/vehicle/SourceManager.java" \
  "$SRC/com/car2hass/vehicle/SnapshotStore.java" \
  "$SRC/com/car2hass/vehicle/LocationSource.java" \

echo "=== Compiling Phase-4 research UI model ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/RegistryStore.java" \
  "$SRC/com/car2hass/vehicle/ResearchUiModel.java"

echo "=== Compiling Phase-5 probe uploader (pure parts) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/AppInfo.java" \
  "$SRC/com/car2hass/NetSafety.java" \
  "$SRC/com/car2hass/AppApi.java" \
  "$SRC/com/car2hass/vehicle/DeviceAnon.java" \
  "$SRC/com/car2hass/ProbeUploader.java"

echo "=== Compiling Phase-2 probe engine tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/ValueStoreTest.java" \
  "$TEST/com/car2hass/vehicle/RegistryStoreTest.java" \
  "$TEST/com/car2hass/vehicle/ProbeResultTest.java" \
  "$TEST/com/car2hass/vehicle/ProfileScorerTest.java" \
  "$TEST/com/car2hass/vehicle/BrandSelectorTest.java" \
  "$TEST/com/car2hass/vehicle/CommandProberTest.java" \
  "$TEST/com/car2hass/vehicle/ProbeReportTest.java" \
  "$TEST/com/car2hass/vehicle/VehicleResearchTest.java"

echo "=== Compiling VinResolver ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/VinResolver.java"

echo "=== Compiling VinResolverTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/VinResolverTest.java"

echo "=== Running VinResolverTest ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.VinResolverTest

echo "=== Compiling LogLimits ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/LogLimits.java"

echo "=== Compiling LogLimitsTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/LogLimitsTest.java"

echo "=== Running LogLimitsTest ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.LogLimitsTest

echo "=== Compiling VoyahAuditModel ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/ProbeResult.java" \
  "$SRC/com/car2hass/vehicle/ReportPrivacyFilter.java" \
  "$SRC/com/car2hass/vehicle/VoyahAuditModel.java"

echo "=== Compiling VoyahAuditModelTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/VoyahAuditModelTest.java"

echo "=== Running VoyahAuditModelTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.vehicle.VoyahAuditModelTest

echo "=== Compiling VehicleTabState ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/ValueStore.java" \
  "$SRC/com/car2hass/vehicle/VehicleTabState.java"

echo "=== Compiling VehicleTabStateTest ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/VehicleTabStateTest.java"

echo "=== Compiling ReportPrivacyFilterTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/ReportPrivacyFilterTest.java"

echo "=== Compiling Phase-3 source manager tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/SourceManagerTest.java" \
  "$TEST/com/car2hass/vehicle/SnapshotStoreTest.java" \
  "$TEST/com/car2hass/vehicle/LocationSourceTest.java" \

echo "=== Compiling Phase-4 research UI model test ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/ResearchUiModelTest.java"

echo "=== Compiling Phase-5 probe uploader tests ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/DeviceAnonTest.java" \
  "$TEST/com/car2hass/ProbeUploaderTest.java"

echo "=== Compiling Phase-6 OBD codec (pure classes) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/Elm327Parser.java" \
  "$SRC/com/car2hass/vehicle/ObdPidCodec.java"

echo "=== Compiling Phase-6 OBD codec test ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/ObdCodecTest.java"

echo "=== Compiling ObdError (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/ObdError.java"

echo "=== Compiling ObdErrorTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/ObdErrorTest.java"

echo "=== Compiling Phase-6 OBD transport (pure classes) ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/obd/ObdTransport.java" \
  "$SRC/com/car2hass/vehicle/obd/Elm327Io.java"

echo "=== Compiling BtConnectPolicy ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/vehicle/obd/BtConnectPolicy.java"

echo "=== Compiling BtConnectPolicyTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/vehicle/obd/BtConnectPolicyTest.java"

echo "=== Compiling Phase-6 TcpTransport (needs LogBuffer stub) ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/vehicle/obd/TcpTransport.java"

echo "=== Compiling Phase-6 OBD transport test ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 \
  "$TEST/com/car2hass/vehicle/obd/ObdIoTest.java"

echo "=== Compiling VehicleResearch ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$SRC/com/car2hass/AppInfo.java" "$SRC/com/car2hass/vehicle/VehicleResearch.java"

echo "=== Compiling VehicleResearchTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR" -source 17 -target 17 "$TEST/com/car2hass/vehicle/VehicleResearchTest.java"

echo "=== Compiling KeepAliveGuard ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17   "$SRC/com/car2hass/service/KeepAliveGuard.java"
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17   "$TEST/com/car2hass/KeepAliveGuardTest.java"

echo "=== Compiling ResearchCheckpoint ==="
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17   "$SRC/com/car2hass/vehicle/ResearchCheckpoint.java"
javac -d "$OUT" -classpath "$OUT:$JSON_JAR" -source 17 -target 17   "$TEST/com/car2hass/vehicle/ResearchCheckpointTest.java"

echo "=== Running tests ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.SignalTranslatorTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.NetSafetyTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.DiplusApiTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.DiplusErrorClassifierTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.UnsupportedRecoveryGateTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.DashboardLogicTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.RuleOperatorTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.RuleEvaluatorTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.AntiLoopGuardTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.rules.NewModelTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.rules.RuleMigrationTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.rules.RuleEdgeLogicTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.rules.RuleTriggerLogicTest

echo "=== Running RuleDescribeTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.rules.RuleDescribeTest

echo "=== Running RuleTestEvaluationTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.rules.RuleTestEvaluationTest

echo "=== Running RuleStalenessTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.rules.RuleStalenessTest
echo "=== Running RuleConnectorEditorTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.rules.RuleConnectorEditorTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.SensorValueHistoryTest
java -cp "$OUT:$JSON_JAR" com.car2hass.GeofenceZoneTest
java -cp "$OUT" com.car2hass.GeofenceRowTextTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.PresetIconResolverTest
java -cp "$OUT" com.car2hass.LogDedupTest
java -cp "$OUT:$JSON_JAR" com.car2hass.PresetParamValuesTest

echo "=== Running SendHistoryCoreTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.SendHistoryCoreTest

echo "=== Running CloudBatchBufferTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.CloudBatchBufferTest

echo "=== Running CloudQueuePolicyTest ==="
java -cp "$OUT" com.car2hass.CloudQueuePolicyTest

echo "=== Running CloudSyncDecisionTest ==="
java -cp "$OUT" com.car2hass.CloudSyncDecisionTest

echo "=== Running CloudSettingsJsonTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.CloudSettingsJsonTest

echo "=== Running ProbeUploadDecisionTest ==="
java -cp "$OUT" com.car2hass.ProbeUploadDecisionTest

echo "=== Running LogUploadDecisionTest ==="
java -cp "$OUT" com.car2hass.LogUploadDecisionTest

echo "=== Running DiPlusHealthTest ==="
java -cp "$OUT" com.car2hass.vehicle.DiPlusHealthTest

echo "=== Running SignalCanonicalizerTest ==="
java -cp "$OUT" com.car2hass.vehicle.SignalCanonicalizerTest

echo "=== Running QueueIndicatorTest ==="
java -cp "$OUT" com.car2hass.QueueIndicatorTest

echo "=== Running TelemetryAgeTest ==="
java -cp "$OUT" com.car2hass.TelemetryAgeTest

echo "=== Running UiRefreshThrottleTest ==="
java -cp "$OUT" com.car2hass.UiRefreshThrottleTest

echo "=== Running PhoneSensorsTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.PhoneSensorsTest

echo "=== Running TelemetryGroupsTest ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.TelemetryGroupsTest

echo "=== Running WorkerRetryPolicyTest ==="
java -cp "$OUT" com.car2hass.vehicle.WorkerRetryPolicyTest

echo "=== Running ChannelWorkerRegistryTest ==="
java -cp "$OUT" com.car2hass.vehicle.ChannelWorkerRegistryTest

echo "=== Running ChannelWorkerStatusTest ==="
java -cp "$OUT" com.car2hass.vehicle.ChannelWorkerStatusTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.SentinelDecoderTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.ParamDecoderTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.NativeSignalMapTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.NativeCommandBuilderTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.NativeOutputParserTest
java -cp "$OUT" com.car2hass.NativeSyncGateTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.NativeReaderTest
java -cp "$OUT:$ANDROID_JAR" com.car2hass.NativeCommandWriterTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.SensorCommandMapTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.NativeCommandMapTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.CommandWriterTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.CommandWriterFallbackTest

echo "=== Running LocationPolicyTest ==="
java -cp "$OUT" com.car2hass.vehicle.LocationPolicyTest

echo "=== Running VoyahReadPolicyTest ==="
java -cp "$OUT" com.car2hass.vehicle.VoyahReadPolicyTest

echo "=== Running VoyahValueDecoderTest ==="
java -cp "$OUT" com.car2hass.vehicle.VoyahValueDecoderTest

echo "=== Running VoyahDirectCodecTest ==="
java -cp "$OUT" com.car2hass.vehicle.VoyahDirectCodecTest

echo "=== Running VoyahIdentityTest ==="
java -cp "$OUT" com.car2hass.vehicle.VoyahIdentityTest

echo "=== Running VehicleProfileTest ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.vehicle.VehicleProfileTest

echo "=== Running ChannelResultTest ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.vehicle.ChannelResultTest

echo "=== Running FirstRunFlowTest ==="
java -cp "$OUT" com.car2hass.FirstRunFlowTest

echo "=== Running UploadRetryPolicyTest ==="
java -cp "$OUT" com.car2hass.UploadRetryPolicyTest

echo "=== Running HaAddressTest ==="
java -cp "$OUT" com.car2hass.HaAddressTest

echo "=== Running HaEndpointConfigTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.HaEndpointConfigTest

echo "=== Running EndpointMigrationTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.EndpointMigrationTest

echo "=== Running IntegrationInfoTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.IntegrationInfoTest

echo "=== Running CommandPollClassifierTest ==="
java -cp "$OUT" com.car2hass.CommandPollClassifierTest

echo "=== Running HaWorkerPolicyTest ==="
java -cp "$OUT" com.car2hass.HaWorkerPolicyTest

echo "=== Running EndpointRouterTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.EndpointRouterTest

echo "=== Running HaCommandUrlsTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.HaCommandUrlsTest

echo "=== Running CloudSettingsPayloadMultiTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.CloudSettingsPayloadMultiTest

echo "=== Running HaPayloadJsonTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.HaPayloadJsonTest

echo "=== Running ProbeSchedulePolicyTest ==="
java -cp "$OUT" com.car2hass.ProbeSchedulePolicyTest

echo "=== Running ResearchChannelPolicyTest ==="
java -cp "$OUT:$ANDROID_JAR" com.car2hass.vehicle.ResearchChannelPolicyTest

echo "=== Running VehicleResearchTest ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.VehicleResearchTest

echo "=== Running KeepAliveGuardTest ==="
java -cp "$OUT" com.car2hass.KeepAliveGuardTest

echo "=== Running ResearchCheckpointTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.vehicle.ResearchCheckpointTest

echo "=== Running ValueStoreTest ==="
java -cp "$OUT" com.car2hass.vehicle.ValueStoreTest

echo "=== Running VehicleTabStateTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.vehicle.VehicleTabStateTest

echo "=== Running ChannelGateTest ==="
java -cp "$OUT" com.car2hass.vehicle.ChannelGateTest

echo "=== Running CommandVisibilityTest ==="
java -cp "$OUT" com.car2hass.vehicle.CommandVisibilityTest

echo "=== Running ChannelAvailabilityTest ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.vehicle.ChannelAvailabilityTest

echo "=== Running MethodRegistryTest ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.MethodRegistryTest

echo "=== Running MethodProbeCoreTest ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.MethodProbeCoreTest

echo "=== Running MethodProberTest ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.MethodProberTest

echo "=== Running ChannelPriorityTest ==="
java -cp "$OUT" com.car2hass.vehicle.ChannelPriorityTest

echo "=== Running ChannelIdsTest ==="
java -cp "$OUT" com.car2hass.vehicle.ChannelIdsTest

echo "=== Running DerivedAggregatesTest ==="
java -cp "$OUT" com.car2hass.DerivedAggregatesTest

echo "=== Running Phase-2 probe engine tests ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.RegistryStoreTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.BrandSelectorTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.ProbeResultTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.ProfileScorerTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.CommandProberTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.ProbeReportTest

echo "=== Running ReportPrivacyFilterTest ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.ReportPrivacyFilterTest

echo "=== Running Phase-3 source manager tests ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.SourceManagerTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.SnapshotStoreTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.LocationSourceTest

echo "=== Running Phase-4 research UI model test ==="
java -cp "$OUT:$JSON_JAR" com.car2hass.vehicle.ResearchUiModelTest

echo "=== Running Phase-5 probe uploader tests ==="
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.vehicle.DeviceAnonTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.ProbeUploaderTest

echo "=== Compiling UpdateChecker ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$SRC/com/car2hass/AppInfo.java" \
  "$SRC/com/car2hass/LogBuffer.java" \
  "$SRC/com/car2hass/UpdateChecker.java"

echo "=== Compiling UpdateCheckerTest ==="
javac -d "$OUT" -classpath "$OUT:$ANDROID_JAR:$JSON_JAR" -source 17 -target 17 \
  "$TEST/com/car2hass/UpdateCheckerTest.java"

echo "=== Running Phase-6 OBD codec test ==="
java -cp "$OUT" com.car2hass.vehicle.ObdCodecTest

echo "=== Running ObdErrorTest ==="
java -cp "$OUT" com.car2hass.vehicle.ObdErrorTest

echo "=== Running Phase-6 OBD transport test ==="
java -cp "$OUT" com.car2hass.vehicle.obd.ObdIoTest
java -cp "$OUT" com.car2hass.vehicle.obd.BtConnectPolicyTest
java -cp "$OUT" com.car2hass.vehicle.Elm327SessionTest
java -cp "$OUT" com.car2hass.vehicle.Elm327IoTest
java -cp "$OUT:$JSON_JAR:$ANDROID_JAR" com.car2hass.UpdateCheckerTest

echo "=== Compiling DeltaSnapshotBuilder (pure) ==="
javac -d "$OUT" -source 17 -target 17 "$SRC/com/car2hass/DeltaSnapshotBuilder.java"

echo "=== Compiling DeltaSnapshotBuilderTest ==="
javac -d "$OUT" -classpath "$OUT" -source 17 -target 17 "$TEST/com/car2hass/DeltaSnapshotBuilderTest.java"

echo "=== Running DeltaSnapshotBuilderTest ==="
java -cp "$OUT" com.car2hass.DeltaSnapshotBuilderTest
