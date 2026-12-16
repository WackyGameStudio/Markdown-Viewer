# Android 태블릿 펜 활용과 화면 유지 시간 분석

조사일: 2026-09-08. 대상: 현재 `mobile/android` 작업 디렉터리와 사용자가 설명한 샤오신패드 프로 GT 11.1인치 + 레노버 프로 펜.

**최종 펜 용도: 화면에서 떨어진 곳에서 본문을 위·아래로 스크롤하는 독서 리모컨.** 사용자가 이후 위쪽 스크롤도 요청했고 태블릿을 연결해 구현·검증 진행을 요청했다. 필기·주석·호버 기능은 현재 범위에 포함하지 않는다.

**연결 후 실측:** TB710FU, Android 16 / API 36, ROW ZUI 17.5.04.070에서 `Lenovo Tab Pen Pro Consumer Control` 장치(VID `17ef`, PID `61a1`)를 확인했다. 실제 몸통 슬라이드를 받아 아래 `612`, 위 `613`의 DOWN/UP 쌍이 `MainActivity.dispatchKeyEvent`까지 전달되는 것을 확인했다. `/system/usr/keylayout/Vendor_17ef_Product_61a1.kl`의 HID 사용 코드 `0x0c0612` / `0x0c0613` 매핑과 일치한다. 더블탭 `601`은 이번 구현에서 사용하지 않는다.

이하 본문은 기기 연결 전 작성한 조사 기록이며 ‘미확인’, ‘구현 전’, 아래 방향만 다룬 제안은 당시 시점의 판단이다. 연결 후 구현과 검증 결과는 [펜 원격 스크롤 구현 기록](2026-09-08-android-pen-scroll-implementation.md)에 정리한다. 최신 판단에는 이 문서 상단과 구현 기록을 우선한다.

**판정 개요**

| 요청·기능 | 현재 판단 | 남은 조건 |
| --- | --- | --- |
| 앱을 보는 동안 화면 계속 켜기 | 구현 가능 | 영상 화면과 공통 제어 통합 |
| 마지막 조작 후 5·10·30분간 화면 유지 | 구현 가능 | 시간이 지나면 유지 요청 해제; 실제 소등은 시스템 정책 적용 |
| 정확히 N분 뒤 실제 화면 소등·잠금 | 일반 화면 유지 API만으로 보장 불가 | 시스템 설정 변경 또는 별도 잠금 권한 검토 |
| 레노버 펜 원격 신호 하나 → 아래로 일정량 스크롤 | 조건부 가능 | 몸통 슬라이드나 더블탭 중 구분 가능한 신호가 앱에 들어와야 함 |

**펜의 공통 기능은 ‘기능별 지원 확인’으로 접근해야 한다**

이 부분은 처음 요청에 따라 조사한 배경 자료다. 아래의 필기·호버·햅틱 활용 예는 현재 구현 범위나 후속 작업 목록에 포함하지 않는다.

펜은 화면 입력만 제공하는 제품과 별도의 무선 원격 조작까지 제공하는 제품을 구분해야 한다. 화면에서 글씨를 잘 쓰는 펜이라도 멀리 떨어진 위치에서 버튼·제스처를 전달한다고 볼 수 없다. 앱에서 공통화할 대상은 제조사 이름보다 Android가 전달하는 입력이다. Android는 필압·기울기·방향·호버 등의 표준 경로를 제공하지만 기기별 지원 차이가 있다. [Android 스타일러스 가이드](https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/advanced-stylus-features)

| 기능 | 공통 처리 경로·조건 | 이 앱에서의 활용 |
| --- | --- | --- |
| 화면 클릭·드래그 | 기본 포인터 입력. 일반 정전식 펜처럼 손가락과 구분되지 않는 제품도 고려 | 링크 선택, 본문 이동, 도구 버튼 |
| 펜/손가락 구분 | `MotionEvent.getToolType(pointerIndex)`; 웹은 전달되는 `pointerType` 확인 | 손가락은 이동, 펜은 선택/주석 등 용도 분리 |
| 필압 | `getPressure()`와 입력 장치의 축 범위 확인 | 향후 밑줄·형광펜·필기 굵기; 원격 스크롤과는 별개 |
| 기울기·방향 | `AXIS_TILT`, `AXIS_ORIENTATION`; 미지원·고정값 고려 | 주석 펜촉 표현, 선택적 보조 동작 |
| 가까운 거리의 호버 | `ACTION_HOVER_*`, 지원 시 `AXIS_DISTANCE` | 링크 미리보기, 선택적 가장자리 자동 스크롤 |
| 펜 버튼 | `BUTTON_STYLUS_PRIMARY/SECONDARY`; 지원되는 기기는 `KeyEvent`도 확인 | 도구 전환, 페이지 이동, 집중 모드 |
| 손바닥 오입력 취소 | `ACTION_CANCEL`, API 33 이상 `FLAG_CANCELED` 대응 | 주석·선택·제스처의 잘못된 입력 취소 |
| 검색창 등의 손글씨 입력 | Android 14 이상 지원 입력 필드와 IME 조합 | 검색어 필기 입력; 본문에 주석을 저장하는 기능과 별개 |
| 원격 버튼·몸통 슬라이드·공중 동작 | OS가 변환한 키/스크롤 또는 제조사별 연동 | 독서 리모컨 |
| 펜 자체 햅틱·배터리·센서 | 별도 장치 노출이나 제조사 API 필요 | 상태 표시, 동작 피드백; 일괄 보장하지 않음 |

표준 버튼 상태는 API 23부터, `KEYCODE_STYLUS_BUTTON_PRIMARY` 등 전용 키 코드는 API 34부터 제공된다. API 34 미만에서도 펜 버튼이 전혀 불가능한 것은 아니다. OS가 기존 키 코드나 버튼 상태로 전달하는지 확인해야 한다. [MotionEvent](https://developer.android.com/reference/android/view/MotionEvent), [KeyEvent](https://developer.android.com/reference/android/view/KeyEvent#KEYCODE_STYLUS_BUTTON_PRIMARY)

호버는 화면의 디지타이저가 펜을 인식하는 가까운 범위의 입력이다. 소파 등 화면에서 떨어진 곳에서 조작하는 원격 기능을 호버로 대체할 수 없다. 또한 손바닥 취소는 이미 들어온 입력을 되돌리는 처리까지 필요할 수 있다. [Android 펜 입력·호버·오입력 처리](https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/advanced-stylus-features)

검색 입력은 지원되는 OS·키보드·필드에서 사용할 수 있다. Android 문서는 Android 14 이상의 `EditText`와 WebView 입력 위젯의 기본 지원을 설명하며, 비밀번호 필드는 예외다. Compose 검색 UI도 현재 사용 중인 컴포넌트와 IME로 별도 확인한다. [입력 필드의 스타일러스 지원](https://developer.android.com/develop/ui/views/touch-and-input/stylus-input/stylus-input-in-text-fields)

삼성은 지원 기기의 S Pen BLE 신호를 프레임워크에서 키 이벤트로 바꾸고 앱이 매핑을 선언하는 Air Actions 인터페이스를 공개한다. 이는 제조사 연동의 사례이며 레노버에 그대로 적용되는 API는 아니다. S Pen도 해당 기기·펜의 원격 지원 여부를 따로 확인해야 한다. [Samsung Air Actions](https://developer.samsung.com/galaxy-spen-remote/air-actions.html)

**사용자 기기와 레노버 프로 펜에서 확인한 범위**

레노버 중국 지원 문서는 샤오신패드 Pro GT를 `TB710FU`로 식별한다. 펜은 사용자 설명과 제품 소개를 바탕으로 1세대 `联想手写笔 Pro / Lenovo Tab Pen Pro (AP600U)`를 우선 조사 대상으로 삼았다. 소유 펜의 모델 번호는 아직 대조하지 못했으므로 AP600U 상세 사양은 이 모델일 때 적용된다. 비슷한 이름의 Windows용 Lenovo Pen Pro나 Pro 2세대 사양을 섞어 적용하면 안 된다. [TB710FU 공식 지원 문서](https://iknow.lenovo.com.cn/detail/431053), [샤오신 Pro GT와 동봉 펜 소개](https://club.lenovo.com.cn/thread-9441840-1-1.html)

| AP600U 공식 확인 사항 | 앱에서의 해석 |
| --- | --- |
| 8,192단계 필압, 기울기 감지 | 필기 입력 활용 후보. 앱에 전달되는 범위·정밀도는 실측 |
| BLE 페어링, Remote Control, Touch Film | 몸통 터치로 원격 제어하는 하드웨어 기반이 있음 |
| 더블탭, 위로 슬라이드, 아래로 슬라이드 | 사용자 아이디어와 직접 관련된 제스처가 존재 |
| 햅틱과 6-DoF 항목 | 하드웨어 지원 사양. 앱의 진동 제어·센서 접근 권한을 의미하지 않음 |
| 자기 부착과 무선 충전, 시스템에서 배터리 확인 | 주로 태블릿 펌웨어·설정이 담당하는 기능 |

근거: [AP600U 공식 상세 사양](https://support.lenovo.com/pr/en/accessories/acc500381-overview-lenovo-tab-pen-pro-ap600u), [AP600U 공식 FAQ](https://support.lenovo.com/ae/en/solutions/ht518755).

FAQ는 제스처 결과가 사용하는 앱에 따라 달라질 수 있다고 설명한다. 샤오신 Pro GT 소개에는 몸통 슬라이드로 복사·붙여넣기, 더블탭과 슬라이드로 카메라 원격 조작을 하는 예가 있다. 따라서 **‘펜에 해당 제스처가 없다’고 판단할 근거는 없으며, 우리 앱까지 전달되는 경로가 조사 대상**이다. [AP600U FAQ](https://support.lenovo.com/ae/en/solutions/ht518755), [레노버 제품 소개](https://club.lenovo.com.cn/thread-9441840-1-1.html)

이번 공식 지원 사이트·중국어/영어 개발 자료 검색에서는 AP600U의 몸통 터치 원시 값, 전용 이벤트 규격, 외부 앱용 햅틱 제어를 명시한 공개 Lenovo Android SDK 문서를 찾지 못했다. 이는 공개 지원이 없다는 확정 결론은 아니다. 제조사 제휴 문서나 펌웨어별 표준 키 전달 경로가 존재할 수 있다. 임의의 BLE UUID·키 코드·방송 Intent를 가정해 구현할 단계는 아니다.

제품 사양 페이지는 펜 프로토콜을 LPP로 기재하고, FAQ는 LPP/USI 화면을 언급한다. 이 설명만으로 다른 모든 USI 태블릿과 전체 기능이 호환된다고 판정하지 않는다. 원격 기능은 펜·태블릿·OS 조합으로 검증한다. [AP600U 사양](https://support.lenovo.com/pr/en/accessories/acc500381-overview-lenovo-tab-pen-pro-ap600u), [호환성 FAQ](https://support.lenovo.com/ae/en/solutions/ht518755)

**원격 신호 하나로 아래로 스크롤하기**

```text
펜 몸통의 슬라이드 (수신이 안 되면 더블탭 신호 확인)
  → 태블릿 시스템/제조사 서비스
  → [실측 필요] 키 이벤트 / 스크롤 값 / 제조사 콜백
  → 앱의 입력 해석과 사용자 바인딩
  → 현재 문서에 스크롤 내리기 명령
```

| 실제 앱 수신 결과 | 구현할 수 있는 경험 | 한계 |
| --- | --- | --- |
| 슬라이드 또는 더블탭 이벤트가 조작당 한 번 | 한 번 조작할 때 본문을 일정량 아래로 이동 | 현재 요구사항에 충분 |
| 키 DOWN/UP 또는 반복 이벤트 | 한 번의 조작을 한 번의 이동으로 처리 | 같은 조작이 두 번 실행되지 않도록 정규화 |
| 연속 위치·이동량 | 일정량 이동 명령으로 변환 가능 | 연속 값 수신은 필수 조사·구현 조건이 아님 |
| 시스템이 직접 터치/휠을 만들어 전달 | 기존 스크롤이 이미 동작할 수 있음 | 앱이 추가 처리하면 이중 스크롤 위험 |
| 시스템 앱에서만 동작하고 우리 앱에는 무신호 | 지원 설정·공개 제조사 연동 경로 추가 조사 | 앱 코드만으로 없는 입력을 만들어낼 수 없음 |

일반 스크롤 이벤트는 `ACTION_SCROLL`과 `AXIS_VSCROLL` 등으로 전달될 수 있다. 이 경로를 확인할 가치는 있지만 AP600U가 해당 축을 보낸다는 증거는 아직 없다. [Android MotionEvent 스크롤 규약](https://developer.android.com/reference/android/view/MotionEvent#AXIS_VSCROLL)

권장 UX는 **화면에서 떨어져 펜을 한 번 조작하면 본문이 반 화면 정도 아래로 스크롤되어 다음 내용이 보이는 방식**이다. 반 화면은 초기 설계 제안이며, 필요하면 기존 설정에서 이동량을 조절할 수 있다.

- 몸통 슬라이드를 우선 확인하고, 수신 가능한 원격 제스처 하나를 ‘스크롤 내리기’에 연결한다.
- 더블탭은 슬라이드 신호를 받을 수 없을 때 같은 동작에 연결할 수 있는 대안이다.
- 한 번의 물리 조작을 한 번의 이동으로 처리하고 문서 끝에서 멈춘다. 앱 이탈·문서 전환 때 진행 중인 이동을 종료한다.
- 펜으로 스크롤하면 화면 유지 타이머의 마지막 조작 시각도 갱신한다.

한 번의 원격 이벤트만 받아도 부드러운 스크롤 애니메이션을 만들 수 있다. 방향 구분·연속 센서 값·자동 스크롤 시작/정지는 이번 기능의 필수 요소가 아니다.

**현재 소스에서 확인한 적용 지점**

앱은 Kotlin·Compose 셸, APK에 포함된 문서 WebView, 스크립트가 비활성화된 HTML WebView, Media3 영상 플레이어로 구성된다. 빌드 설정은 `minSdk 28`, `targetSdk/compileSdk 37`이다. [Android 구성](../../mobile/android/README.md), [빌드 설정](../../mobile/android/app/build.gradle.kts)

| 위치 | 현재 상태 | 추가할 처리 |
| --- | --- | --- |
| `MainActivity.kt` | 문서 Intent 처리; 펜 전용 입력 수집 없음 | 수신 키·일반 모션 확인, 화면 유지 수명 관리 |
| `ViewerInteractions.kt` | 손가락 제스처와 7개 앱 동작; 동작당 트리거 하나 | ‘스크롤 내리기’ 동작 하나와 확인된 원격 트리거 추가 |
| `ViewerSettingsRepository.kt` | DataStore; 영상 전용 `videoKeepScreenOn` 기본 true | 화면 유지 모드·시간과 펜 설정 저장 |
| `ViewerSettingsDialog.kt` | 기존 일반·제스처 바인딩·영상 설정 | 같은 설정 화면 안에서 확장 |
| 웹 `gestures.ts` | 커스텀 포인터 제스처에서 `pointerType !== 'touch'` 제외 | 원격 명령은 별도 경로로 전달; 펜 접촉 제스처 확장 불필요 |
| `NativeDocumentGestures.kt` | `PointerType.Touch`만 커스텀 인식 | 원격 입력 수신 확인과 분리; 필기·호버 지원 추가 불필요 |
| `GestureHtmlWebView.kt` | 손가락만 추가 제스처 인식, 펜은 `super.onTouchEvent` | HTML 기본 입력을 유지하며 명시적 명령 연결 |
| `bridge.ts` / `DocumentWebView.kt` | 문서 설정·목차 이동 통로, 일반 스크롤 명령 없음 | 신뢰된 번들에 문서 명령 통로 추가 |
| `VideoPlayer.kt` | 재생 중 `hostView.keepScreenOn`, 해제 시 false | 공통 화면 유지 제어기로 요청 통합 |

근거: [Activity](../../mobile/android/app/src/main/java/com/example/markdownviewer/MainActivity.kt), [동작·바인딩](../../mobile/android/app/src/main/java/com/example/markdownviewer/model/ViewerInteractions.kt), [설정 저장](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/ViewerSettingsRepository.kt), [설정 UI](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/components/ViewerSettingsDialog.kt), [웹 제스처](../../mobile/android/viewer-web/src/gestures.ts), [Compose 제스처](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/NativeDocumentGestures.kt), [HTML 제스처](../../mobile/android/app/src/main/java/com/example/markdownviewer/web/GestureHtmlWebView.kt), [웹 브리지](../../mobile/android/viewer-web/src/bridge.ts), [영상 플레이어](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/components/VideoPlayer.kt).

‘펜 제외’는 앱이 추가한 멀티탭 등의 인식기에서 제외한다는 뜻이다. WebView나 Android의 기본 펜 클릭·선택·스크롤까지 모두 차단되어 있다는 뜻은 아니다. 반대로 몸통 더블탭은 화면을 펜촉으로 두 번 두드리는 이벤트와 다르므로 웹 `dblclick`만 추가해서 해결되지 않는다.

기존 ‘제스처 바인딩’ 설정에 ‘스크롤 내리기’ 동작 하나를 추가하고, 실기기에서 확인된 원격 트리거를 연결하면 된다. 새 동작이므로 기존 집중 모드 등의 손가락 연결을 교체하거나 동작당 복수 트리거 구조로 전면 개편할 필요가 없다.

원격 입력은 `SOURCE_STYLUS`로만 걸러서는 안 된다. 시스템이 키보드·미디어 리모컨처럼 전달할 수도 있으므로 진단 단계는 해당 앱에 도착한 키와 일반 모션을 함께 확인한다. 실제 동작은 사용자가 지정한 입력만 처리하며, 일반 키보드의 방향키·태블릿 볼륨 버튼·검색 입력을 일괄 가로채지 않는다.

**문서 종류에 맞는 명령으로 연결해야 한다**

| 문서 | 권장 구현 |
| --- | --- |
| Markdown | `.markdown-scroll`의 실제 본문 컨테이너를 스크롤 |
| DOCX | 해당 `.office-stage`의 스크롤 컨테이너 이동 |
| PDF | 현재 페이지 영역의 아래 스크롤; 다음 페이지 전환은 별도 동작이므로 자동으로 추가하지 않음 |
| PPTX | 슬라이드 전환은 이번 스크롤 기능에 포함하지 않음 |
| 이미지 | 스크롤 가능한 표시 영역의 아래 이동; 확대·파일 이동 동작 추가 없음 |
| HTML | JavaScript를 켜지 않고 네이티브 `WebView.scrollBy/pageDown` 경로 검토 |
| 영상 | 원격 재생·탐색 동작 추가 없음; 기존 화면 유지 설정은 공통 제어에 통합 |

현재 웹 뷰어는 내부 컨테이너를 사용하므로 바깥 WebView나 `window.scrollBy()`만 움직여서는 Markdown 본문이 이동하지 않을 수 있다. PDF도 현재 페이지를 렌더링하는 구조라 스크롤 끝에 도달했다고 다음 페이지가 자동으로 생기는 구조가 아니다. [Markdown 컨테이너](../../mobile/android/viewer-web/src/MarkdownReader.tsx), [PDF·Office 렌더러](../../mobile/android/viewer-web/src/viewer.tsx), [HTML WebView](../../mobile/android/app/src/main/java/com/example/markdownviewer/web/HtmlDocumentWebView.kt)

명령은 앱이 소유한 현재 문서에 전달하면 된다. 다른 앱 위에 가짜 터치를 주입하는 기능이나 접근성 서비스는 원격 독서 조작의 기본 요구사항이 아니다. 설정창·파일 선택창·비밀번호 창·텍스트 편집 중에는 본문 이동을 멈추고, 문서 식별자와 로딩 상태를 확인해 오래된 명령이 새 문서에 실행되지 않게 한다.

특히 현재 `reader.ts`는 이미지 등의 늦은 로딩 중 읽기 위치를 복원하고, 사용자 `pointerdown/touchstart/wheel/keydown` 입력과 `reader-navigation` 이벤트로 복원을 중단한다. 네이티브에서 JS 스크롤 명령만 보내면 이 중단 경로를 지나지 않아 복원 로직이 다시 위치를 되돌릴 수 있다. 원격 명령에서도 기존 `reader-navigation` 이벤트를 먼저 보내 복원을 중단하고, 이동 뒤 기존 위치 저장을 사용해야 한다. [읽기 위치 복원](../../mobile/android/viewer-web/src/reader.ts)

펜 용도가 원격 스크롤로 확정되었으므로 주석 저장, 필압 표현, 펜 선택 모드와 문서 좌표 매핑은 구현 작업에 포함하지 않는다.

**화면 계속 켜기와 자동 소등의 차이**

`FLAG_KEEP_SCREEN_ON` 또는 `View.keepScreenOn`은 앱이 표시되는 동안 화면 유지 요청을 하는 표준 방법이다. 별도 위험 권한이나 화면용 WakeLock을 추가할 필요가 없다. 앱이 백그라운드로 가면 시스템은 정상적으로 화면을 끌 수 있다. 사용자가 전원 버튼으로 끄는 것을 막거나 꺼진 화면을 다시 켜는 기능은 아니다. [Android 화면 유지 가이드](https://developer.android.com/develop/background-work/background-tasks/awake/screen-on)

| 방식 | 가능한 것 | 영향·제약 | 권장도 |
| --- | --- | --- | --- |
| 화면 유지 플래그 | 계속 켜기, N분 동안 자동 꺼짐 방지 | 해제 시각과 실제 소등 시각은 다름 | 기본 구현 |
| `Settings.System.SCREEN_OFF_TIMEOUT` | 시스템의 무조작 시간 변경 | `WRITE_SETTINGS` 특별 접근 허용 필요; 기기 전체 설정 | 명시적 선택이 있을 때만 검토 |
| `DevicePolicyManager.lockNow()` | 타이머 만료 시 잠금 요청 | 활성 기기 관리자·force-lock 정책 필요; 강한 인증 요구 | 일반 독서 설정에는 과도함 |
| 접근성 `GLOBAL_ACTION_LOCK_SCREEN` | 활성 접근성 서비스에서 잠금 요청 | 별도 서비스 설정·사용자 활성화 필요 | 잠금 기능을 별도로 설계할 때 검토 |
| 앱 밝기를 최소로 하거나 검은 화면 표시 | 화면을 어둡게 보이게 함 | 실제 디스플레이 소등·잠금과 다름 | 소등 기능으로 표시하지 않음 |

시스템 자동 꺼짐 시간을 변경하려면 API 23 이상에서 사용자가 전용 설정 화면을 통해 `WRITE_SETTINGS`를 허용해야 한다. `SCREEN_OFF_TIMEOUT`은 무조작 후 절전 또는 화면 보호기 진입 시간이며, 만료 때 반드시 화면이 꺼진다는 뜻도 아니다. 관리자 제한도 적용된다. 앱이 종료될 때 원래 값을 복원하려 해도 강제 종료·다른 설정 변경과 충돌할 수 있으므로 앱 전용 설정처럼 취급하면 안 된다. [WRITE_SETTINGS 권한](https://developer.android.com/reference/android/Manifest.permission#WRITE_SETTINGS), [SCREEN_OFF_TIMEOUT](https://developer.android.com/reference/android/provider/Settings.System#SCREEN_OFF_TIMEOUT)

기기 관리자 `lockNow()`는 활성 관리자와 `USES_POLICY_FORCE_LOCK`이 필요하고, 호출 뒤 PIN·패턴·암호 같은 강한 인증을 요구한다. 접근성 잠금은 API 28부터 별도 전역 동작으로 제공된다. 둘 다 단순 화면 유지 설정과는 다른 권한·잠금 동작이다. [DevicePolicyManager.lockNow](https://developer.android.com/reference/android/app/admin/DevicePolicyManager#lockNow()), [AccessibilityService 잠금](https://developer.android.com/reference/android/accessibilityservice/AccessibilityService#GLOBAL_ACTION_LOCK_SCREEN)

창별 시간을 설정하는 것처럼 보이는 `WindowManager.LayoutParams.userActivityTimeout`은 AOSP에서 숨겨진 API이며 기존 사용자 시간을 늘리는 용도로도 정의되어 있지 않다. 일반 배포 앱의 구현 기반으로 삼지 않는다. [현재 AOSP WindowManager 정의](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/WindowManager.java)

예를 들어 ‘10분 유지’는 마지막 조작부터 10분 동안 유지 요청을 보내고, 10분이 지나면 요청을 해제하는 방식이다. 이후 시스템 타임아웃 등에 따라 꺼지므로 정확히 10분째 소등되거나 항상 ‘10분 + 시스템 설정 시간’ 뒤에 꺼진다고 약속할 수 없다. 시스템 설정이 ‘끄지 않음’이거나 다른 화면 유지 요청이 남아 있으면 계속 켜질 수도 있다.

**현재 앱에 맞는 화면 유지 설정안**

기존 설정의 ‘일반’ 영역에 다음 선택지를 추가하는 것이 적절하다. 아래 시간은 제품 제안이다.

| 설정 | 동작 |
| --- | --- |
| 시스템 설정 따르기 | 독서 화면에서 별도의 유지 요청 없음 |
| 앱 사용 중 계속 켜기 | 앱이 독서에 사용되는 동안 유지 |
| 마지막 조작 후 일정 시간 유지 | 1·5·10·30·60분 등 선택, 만료 뒤 시스템 자동 꺼짐 허용 |

시간 선택 설명에는 ‘선택한 시간 동안 자동 꺼짐을 방지합니다. 이후에는 기기의 화면 꺼짐 설정을 따릅니다’라고 표시한다. ‘N분 뒤 화면 끄기’는 실제 잠금 기능을 구현한 경우에만 사용한다.

타이머는 마지막 의미 있는 입력을 기준으로 갱신한다. 손가락 조작, 펜 접촉·버튼·원격 스크롤, 실제 키보드 입력을 포함한다. 펜이 가까이 놓여 생기는 호버, 문서 로딩, 스크롤 위치 저장, 재생 시간 갱신, 자동 스크롤 프레임은 무조작 시간을 무한히 연장하지 않아야 한다.

영상에는 이미 ‘재생 중 화면 유지’ 설정이 있고 실제로 적용된다. 현재 `VideoPlayer`는 Compose 호스트 뷰의 값을 직접 쓰며 제거될 때 false로 만든다. 여기에 독서 화면의 별도 writer를 추가하면 서로 덮어쓸 수 있으므로, 하나의 화면 유지 제어기에서 독서 요청과 영상 요청을 합쳐 적용한다. 기본적으로 기존 영상 설정이 켜져 있고 재생 중이면 읽기 유지 시간이 지나도 유지한다. 영상까지 만료 시 중단하는 수면 타이머가 필요하면 별도 동작으로 정의해야 한다. [현재 영상 유지 처리](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/components/VideoPlayer.kt)

구현 시 시간 계산은 단조 시계를 사용하고 회전·재구성으로 타이머가 임의 초기화되지 않게 한다. 앱 이탈·다른 창에 포커스 이동·수동 잠금 때 유지 요청을 재평가하고, 돌아오면 새 독서 세션 시작으로 처리하는 정책이 이해하기 쉽다. 분할 화면에서 앱이 보이지만 사용하지 않는 경우도 확인한다. Compose 설정 대화상자처럼 별도 Window가 생기는 경우에는 활성 창에 유지 정책이 반영되는지도 확인해야 한다.

Manifest에 있는 `WAKE_LOCK`은 현재 오프라인 전송 서비스의 `PARTIAL_WAKE_LOCK`에 쓰인다. 이 CPU 유지 기능은 화면을 계속 켜는 기능을 대신하지 않는다. [전송 서비스](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/OfflineTransferService.kt)

**실기기에서 결론을 확정하는 검증 순서**

1. 태블릿 모델, Android 버전, ZUI/ZUX OS 빌드, 펜 모델·펌웨어를 기록한다. AP600U인지 확인한다.
2. 시스템 펜 설정에서 원격 제어·제스처 모드를 확인하고, 제조사 기본 앱에서 위/아래 슬라이드와 더블탭이 실제로 동작하는지 확인한다. 메뉴 이름은 빌드에 따라 달라질 수 있다.
3. 앱 내부의 임시 입력 진단 화면에서 화면에서 충분히 떨어진 몸통 슬라이드를 관찰하고, 수신되지 않으면 더블탭 신호도 확인한다. 목표는 원격 신호 하나의 확보다.
4. 앱으로 들어오는 `dispatchKeyEvent`, `dispatchGenericMotionEvent`, `dispatchTouchEvent`와 필요하면 View 수준 콜백을 함께 기록한다. 읽기 관찰 단계에서는 이벤트를 소비하지 않는다.
5. 진단 필드는 입력 장치 이름·sources, action, keyCode/scanCode/metaState, buttonState, repeatCount, 스크롤 값과 시간이다. 키 DOWN/UP 중복과 반복 여부를 구분한다. 문서 내용·계정 정보·사용자가 입력한 텍스트는 로그 대상에서 제외한다.
6. 한 번의 조작을 한 번의 ‘스크롤 내리기’ 명령으로 판정할 수 있는지 확인한다. 시스템이 이미 스크롤을 만들어 전달하는 경우 앱의 추가 처리가 이중 이동을 만들지 않아야 한다.
7. 긴 Markdown·DOCX·HTML과 스크롤 가능한 PDF·이미지에서 아래 이동과 읽던 위치 저장을 확인한다. 링크·선택·검색창·설정창, 스크롤 끝에서의 충돌도 확인한다.
8. 펜 연결 해제, 앱 전환, 회전, 분할 화면, 전원 버튼 잠금에서 반복 이동과 화면 유지가 남지 않는지 확인한다.
9. 시스템 타임아웃을 짧게 둔 환경에서 시스템 모드·항상 유지·시간 유지·영상 재생/일시정지 조합의 실제 소등 시각을 측정한다. 충전 중 개발자 옵션의 화면 유지도 측정 조건에 기록한다.

스크롤 축으로 전달되는 경우 `InputDevice.getMotionRange()`와 실제 이벤트를 참고한다. 이번 진단에서는 필압·호버·펜 자체 센서를 조사할 필요가 없다. [InputDevice 공식 API](https://developer.android.com/reference/android/view/InputDevice)

**진행 우선순위와 구현 범위**

| 순서 | 작업 | 완료 판단 |
| --- | --- | --- |
| 1 | 공통 화면 유지 설정과 기존 영상 처리 통합 | 권한 추가 없이 설정 저장·회전·앱 이탈·영상 조합 검증 |
| 2 | 실기기 원격 신호 하나 확인 | 화면에서 떨어진 펜의 슬라이드 또는 더블탭 이벤트 수신 |
| 3 | ‘스크롤 내리기’ 연결 | 한 번의 조작으로 일정량 아래 이동, 끝에서 정지, 위치 저장·중복 처리·화면 유지 타이머 연동 검증 |

펜 기능의 완료 기준은 **화면에서 떨어져 펜을 조작했을 때 본문이 일정량 아래로 스크롤되는 것**이다. 다음 증거는 사용자 태블릿에서 그 동작에 사용할 수 있는 원격 이벤트 하나가 앱에 전달되는지 확인한 기록이다.
