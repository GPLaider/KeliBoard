# KeliBoard Mac handoff — 2026-12-05

## 바로 시작

사용자 지시: HeliBoard 이슈에서 실제로 재현되는 항목을 계속 수정하고 두 검증 기기로 확인한다.
이번 Windows 작업과 검증은 완료됐다. 다음 이슈 조사부터 이어가면 된다.

- Mac 인수 폴더: `/Users/admin/AgentWork/handoffs/keliboard-upstream-20261205`
- Mac 새 체크아웃: 위 폴더의 `repo/`
- 브랜치: `work/upstream-issues-batch-20261201`
- 검증된 제품 코드: `7389fb1e4b628e9d876835c2e8d14cc74a605a53`
- 인수 문서까지 포함한 정확한 HEAD와 각 파일 SHA-256은 패키지 `manifest.json`과 `mac-receipt.json`에 기록된다.
- 상세 결과: `repo/tools/ime-smoke/VALIDATION.md`
- 최신 원본 증거: `evidence/upstream-more-20261205/`
- 코드 이력: `keliboard-upstream.bundle` (해당 브랜치의 독립 복원용 전체 이력)
- APK: `apks/`. 검증용 APK와 AGP 메타데이터는 `prebuilt/`에도 원래 상대 경로로 제공한다.

기존 Mac `/Users/admin/Documents/Codex/KeliBoard`는 `93bebce6` 상태다.
`/Users/admin/orca/workspaces/KeliBoard/coelacanth`에는 다수의 미커밋 변경이 있다.
이번 인수 체크아웃은 별도 저장소이며, 기존 폴더의 브랜치·파일·변경을 보존한다.
기존 미커밋 변경을 자동으로 합치거나 초기화하지 않는다.

## 완료된 변경과 검증 범위

- `7389fb1e`: #2826/#2796 공통 요청에 기호 화면 숫자패드 키의 독립 표시 설정을 추가했다.
  기본값은 표시다. 다른 선택 키가 숨겨진 상태에서 D-pad와 숫자패드를 모두 끄면
  알파벳/기호 화면의 스페이스바 가로 위치와 폭이 같아진다. 두 이슈를 서로 다른 구현으로 중복 집계하지 않는다.
- #2879는 **Ctrl + 마침표 대체 단축키**를 제공했다. 좌우 Ctrl, 잠금 상태,
  반복과 modifier 먼저 해제하는 순서를 처리하며 마침표를 본문에 남기지 않는다.
  **Win + 마침표는 두 기기에서 Android가 Meta 조합을 선점하므로 완전 해결이 아니다.**
  Meta 조합이 IME에 전달되는 환경에서는 코드가 인식한다. 기존 Alt 단독 동작과 옵션도 유지한다.
- `8fb65d5d`: #2094 관련 역방향 선택의 Shift 대소문자 변환이 본문을 중복시키던 문제를 수정했다.
  앵커/포커스 방향과 길이가 변하는 Unicode 변환을 보존한다.
- 그 이전 대량 작업과 이미 있던 수정은 `VALIDATION.md`와 Git 이력을 기준으로 구분한다.
  이미 동작하는 #2936 D-pad 설정과 기존 forward-selection 수정은 새 해결 건수에 넣지 않는다.

최종 **단위 372개, 실패/오류/건너뜀 0**. 실기기 A063/A142에서 **회귀 18개씩**과
기본 입력·설정·러시아어/불가리아어 다국어 smoke가 모두 통과했다.
검증 후 원래 IME, subtype, 하드웨어 키보드 설정을 복원했고 세 임시 패키지를 제거했다.
원래 production 및 `.debug` 데이터는 보존됐다.

실기기는 별도 **unminified `.smoke`** 빌드를 검사했다. 배포용 `.debug`는 빌드·서명·manifest를 확인했으며
그 APK의 실기기 실행 검증과 동일하다고 주장하지 않는다. 하드웨어 단축키는 실기기 InputDispatcher에
주입한 키 이벤트로 검증했으며 실제 USB 키보드를 꽂은 검사는 아니다.

`KeliBoard_4.0.2-debug.apk` SHA-256:
`0a9c46cdf7e23310400765172f43e7aa38a3419209f62e923744c495694caa66`

### 실패 기록을 읽을 때

- 최종 통과 폴더는 `verified-regression-<serial>/`, `original-smoke-<serial>/`이다.
- `focused-device-*`는 숫자패드 검사만 통과했고 Win 조합에서 실패했다. 전체 PASS로 해석하지 않는다.
- 첫 `final-regression-*`의 17/18은 fixture가 기본 이모지 버튼을 켜서 Enter 팝업 대기를 잘못 통과한 것이다.
  fixture 기본값을 false로 복원한 최종 재검사에서는 18/18이다. 제품 Enter 동작을 수정한 것이 아니다.
- `candidates-before.zip`의 줄바꿈 실패는 Robolectric의 미구현 editor action 때문이다.
  수정한 seeded-newline 검사에서는 기존 caps 엔진이 통과한다. 이것을 #2873 재현·해결로 세지 않는다.

## 다음 조사 후보

1. #2802: 이모지 검색 결과 선택 후 키보드가 닫히는 정확한 재현부터 확인한다.
   기존 코드에 host editor 복귀를 기다리는 처리와 단위 검사가 있으므로 새 실패를 먼저 입증한다.
2. #2781: 이모지 검색에서 사용자 배경 이미지가 변형되는 현상. 이번 작업에서는 조사하지 않았다.
   두 기기에서 일반 키보드/이모지 검색의 실제 크기와 배경 비율을 비교한다.
3. #2873: 문장부호 뒤 Enter 후 실제 자동 대문자 상태를 multiline/CAP_SENTENCES 편집기에서 검사한다.
   현재 seeded-newline 통과만으로 실제 Enter/UI 문제까지 해결됐다고 하지 않는다.
4. #2708: Fold 펼침 상태의 floating 재드래그. 현재 두 검증 기기는 비폴더블이므로 동일 조건 재현이 필요하다.
5. #2955/#1545의 구형 Huawei/Android 10 편집기 문제, #2925의 시스템 진동 비활성 상태는
   기존 검증 한계를 확인한 뒤 조사한다. 모든 편집기에 raw DEL을 강제하거나 시스템 설정을 바꿔 해결 처리하지 않는다.

## Mac / Windows 환경

Mac은 Homebrew JDK 21이 `/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`에 있다.
직접 `java -version`을 확인했다. `/usr/libexec/java_home`는 이 JDK를 찾지 못하므로 명시적으로 설정한다.
ADB는 `/opt/homebrew/bin/adb`에 있지만 `/Users/admin/Library/Android/sdk`는 없다.
**Mac SDK/NDK와 실제 Gradle 빌드는 준비·검증한 상태가 아니다.** 필요하면 먼저 SDK 위치/설치를 확인한다.

```sh
cd /Users/admin/AgentWork/handoffs/keliboard-upstream-20261205/repo
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export PATH="$JAVA_HOME/bin:/opt/homebrew/bin:$PATH"
git status --short
git log -2 --oneline
python3 tools/ime-smoke/run.py --help
```

Mac의 `ssh windows`는 `100.89.129.101`, 계정 `user`로 연결되며 실제 접속과 저장소 접근을 확인했다.
Windows USB 기기 목록도 이 경로로 확인했다. 공유 ADB 서버 5037을 종료하거나 재시작하지 않는다.

```sh
ssh windows C:/Users/Administrator/AppData/Local/Android/Sdk/platform-tools/adb.exe devices -l
ssh windows
```

Windows 작업 위치: `D:\AgentWork\worktrees\keliboard\KeliBoard\upstream-issues`.
Mac 수정분은 같은 소스 커밋으로 Windows의 별도 검증 체크아웃에 반영한 뒤 테스트한다.
Mac에서 고친 내용이 Windows 체크아웃에 자동 동기화되는 것은 아니다.

Windows PowerShell 빌드 절차:

```powershell
Set-ExecutionPolicy -Scope Process Bypass -Force
. 'D:\AgentWork\harness\Enter-AgentEnvironment.ps1'
Set-Location 'D:\AgentWork\worktrees\keliboard\KeliBoard\upstream-issues'
$env:JAVA_HOME='D:\AgentWork\cache\jdk21-ime-smoke\jdk-21.0.13+9'
$env:ANDROID_HOME='C:\Users\Administrator\AppData\Local\Android\Sdk'
$env:PYTHONIOENCODING='utf-8'
.\gradlew.bat :app:testRunTestsUnitTest :app:assembleSmoke :app:assembleDebug :tools:ime-smoke:assembleDebug :tools:ime-smoke:assembleDebugAndroidTest '-Pandroid.injected.build.abi=arm64-v8a' --no-daemon
```

JDK 17에서는 Robolectric Android 36이 실패한다. ABI 인자는 PowerShell에서 반드시 따옴표로 감싼다.
SDK platform/build-tools 36, NDK `28.0.13004108`을 사용한다.

## 검증 기기와 실행

| 기기 | ADB serial | 원래 IME (참고용) |
| --- | --- | --- |
| Nothing A063 | `b49e1c7e` | `helium314.keyboard/.latin.LatinIME` |
| Nothing A142 | `000501423003390` | `com.android.inputmethod.latin/.LatinIME` |

두 기기 모두 SDK 36이다. 실행 시 runner가 현재 설정을 새로 캡처·복원하도록 한다.
기기 잠금은 정상적으로 풀려 있어야 한다. 테스트는 `.smoke`, `.imesmoke`, `.imesmoke.test`만 사용한다.
한 serial에서 두 UI 자동화를 동시에 돌리지 않는다. 서로 다른 두 serial은 병렬 검증 가능하다.

```powershell
$adb="$env:ANDROID_HOME\platform-tools\adb.exe"
$run='build/mac-resume-'+(Get-Date -Format 'yyyyMMddTHHmmss')
python tools/ime-smoke/run.py --serial b49e1c7e --adb $adb --test-class io.github.gplaider.keliboard.imesmoke.ImeRegressionTest --expected-tests 18 --instrumentation-timeout 360 --output "$run/regression-b49e1c7e"
python tools/ime-smoke/run.py --serial 000501423003390 --adb $adb --test-class io.github.gplaider.keliboard.imesmoke.ImeRegressionTest --expected-tests 18 --instrumentation-timeout 360 --output "$run/regression-000501423003390"
python tools/ime-smoke/run.py --serial b49e1c7e --adb $adb --output "$run/smoke-b49e1c7e"
python tools/ime-smoke/run.py --serial 000501423003390 --adb $adb --output "$run/smoke-000501423003390"
```

새 테스트를 추가하면 expected-tests도 맞춘다. 매번 비어 있는 새 output 폴더를 사용한다.
PASS 문자열뿐 아니라 `result.json`의 status, cleanup_errors, diagnostic_errors를 모두 확인한다.
Android CLI helper와 UIAutomator는 충돌할 수 있다. runner의 helper 종료 절차를 유지한다.

## 작업 규칙과 보존

`AI_USAGE.md`에 따라 AI 생성 upstream PR/이슈/댓글을 게시하지 않는다. 로컬 fork에서 작업한다.
이전에 허가된 수정과 실기기 검증은 사용자에게 반복 확인하지 말고 진행한다.
별도 agent 위임은 사용자가 명시적으로 요청하거나 적용 지침이 요구할 때만 사용한다.

Windows는 `D:\AgentWork\AGENTS.md`를 따른다. 정리는 항상 `Safe-Cleanup.ps1`과 정확한 절대 경로를 사용한다.
소스·서명 키·원본 실패 로그·raw 실기기 증거·필요 APK를 보존하며 공유 ADB, 타 프로젝트, 기존 Mac 미커밋 작업을 건드리지 않는다.
현재 인수 패키지와 bundle은 다음 작업의 입력이다. 오래된 임시 산출물로 간주해 삭제하지 않는다.
Windows에서 Python stdin을 PowerShell로 넘길 때 비ASCII가 손상될 수 있으므로 파일 UTF-8 또는 Unicode escape를 사용한다.

직전 빌드 정리: 임시 파일 475,673,693B, 실제 Windows D: 여유 증가 476,336,128B.
원본 영수증은 최신 evidence의 `cleanup-plan.json`, `cleanup-receipt.json`에 있다.
