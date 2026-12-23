#!/usr/bin/env bash
set -u

if [[ $# -ne 1 || ! $1 =~ ^emulator-[0-9]+$ ]]; then
    printf 'Penggunaan: bash %s emulator-PORT\n' "$0" >&2
    printf 'Pilih serial dengan adb devices -l. Gunakan AVD khusus tes tanpa data penting.\n' >&2
    exit 2
fi
serial=$1

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." || exit 1
log_dir=$(mktemp -d "${TMPDIR:-/tmp}/stoky-emulator-smoke.XXXXXXXX") || exit 1
log_dir=$(cd -- "$log_dir" && pwd -P) || exit 1
printf 'Log: %s\n' "$log_dir"

run_stage() {
    local stage=$1 status=0
    shift
    {
        printf 'cwd=%s\n' "$PWD"
        printf 'command:'
        printf ' %q' "$@"
        printf '\n'
    } > "$log_dir/$stage.command" || exit 1
    printf '[%s]\n' "$stage"
    "$@" > "$log_dir/$stage.log" 2>&1 || status=$?
    printf '%s\n' "$status" > "$log_dir/$stage.exit" || exit 1
    if (( status != 0 )); then
        reject_stage "$stage" "Perintah keluar dengan status $status." "$status"
    fi
}

reject_stage() {
    local stage=$1 reason=$2 status=${3:-1}
    printf '%s\n' "$reason" > "$log_dir/$stage.failure" || exit 1
    printf '[%s] %s\nKeluaran: %s/%s.log\n' "$stage" "$reason" "$log_dir" "$stage" >&2
    exit "$status"
}

stage_output() {
    tr -d '\r' < "$log_dir/$1.log"
}

app_apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb_cmd=(adb -s "$serial")

run_stage revision git rev-parse HEAD
run_stage worktree git status --short
run_stage java-version java -version
run_stage gradle-version gradle --version
run_stage build-app gradle :app:assembleDebug --stacktrace
run_stage build-test gradle :app:assembleDebugAndroidTest --stacktrace

run_stage devices adb devices -l
run_stage avd-name "${adb_cmd[@]}" emu avd name
run_stage boot "${adb_cmd[@]}" shell getprop sys.boot_completed
[[ $(stage_output boot) == 1 ]] || reject_stage boot 'Emulator belum selesai boot.'
run_stage api "${adb_cmd[@]}" shell getprop ro.build.version.sdk
[[ $(stage_output api) == 34 ]] || reject_stage api 'Verifikasi ini memerlukan AVD API 34.'
run_stage abi-list "${adb_cmd[@]}" shell getprop ro.product.cpu.abilist
run_stage primary-abi "${adb_cmd[@]}" shell getprop ro.product.cpu.abi
abi=$(stage_output primary-abi)
[[ $abi =~ ^[A-Za-z0-9_-]+$ ]] || reject_stage primary-abi 'ABI utama tidak terbaca.'

run_stage inspect-app-apk unzip -Z1 "$app_apk"
if ! grep -Fxq -- "lib/$abi/libstoky_core.so" "$log_dir/inspect-app-apk.log"; then
    reject_stage inspect-app-apk "APK tidak berisi lib/$abi/libstoky_core.so. Periksa target Rust di CI dan app/src/main/jniLibs/$abi/ sebelum merakit ulang."
fi

run_stage install-app "${adb_cmd[@]}" install -r "$app_apk"
if ! stage_output install-app | grep -Fx 'Success' > /dev/null; then
    reject_stage install-app 'ADB tidak melaporkan Success untuk APK aplikasi.'
fi
run_stage install-test "${adb_cmd[@]}" install -r "$test_apk"
if ! stage_output install-test | grep -Fx 'Success' > /dev/null; then
    reject_stage install-test 'ADB tidak melaporkan Success untuk APK tes.'
fi

smoke_class=com.stoky.kyy.SmokeTest
run_stage instrument "${adb_cmd[@]}" shell am instrument -w -r \
    -e class "$smoke_class" \
    com.stoky.kyy.uji.test/androidx.test.runner.AndroidJUnitRunner

# ADB dapat keluar dengan status 0 sekalipun runner melaporkan kegagalan.
# Status per tes: 1 = mulai, 0 = lulus, selain itu bukan kelulusan.
# Kode akhir runner yang normal adalah -1, terpisah dari status per tes.
if ! stage_output instrument | awk -v smoke_class="$smoke_class" '
    BEGIN {
        expected["duplicateSkuErrorIsShownInsideForm"] = 1
        expected["addItemThenSellIt"] = 1
        expected["csvImportThroughRustBridge"] = 1
    }
    /^INSTRUMENTATION_STATUS: class=/ {
        test_class = substr($0, length("INSTRUMENTATION_STATUS: class=") + 1)
    }
    /^INSTRUMENTATION_STATUS: test=/ {
        method = substr($0, length("INSTRUMENTATION_STATUS: test=") + 1)
    }
    /^INSTRUMENTATION_STATUS_CODE: / {
        if ($2 == "0" && test_class == smoke_class && method in expected) passed[method]++
        else if ($2 != "1") failed = 1
        test_class = method = ""
    }
    /^INSTRUMENTATION_(FAILED|ABORTED):/ { failed = 1 }
    /^INSTRUMENTATION_CODE: / { final_code = $2; final_count++ }
    /^[[:space:]]*OK \(3 tests\)[[:space:]]*$/ { summary = 1 }
    END {
        if (failed || final_count != 1 || final_code != "-1" || !summary) exit 1
        for (method in expected) if (passed[method] != 1) exit 1
    }
'; then
    reject_stage instrument 'Runner tidak mengonfirmasi kelulusan ketiga metode SmokeTest. Periksa stack trace pertama di log instrumentasi.'
fi

printf 'Kedua APK berhasil dibangun dan diinstal; ketiga metode SmokeTest lulus (API 34, ABI %s).\n' "$abi"
