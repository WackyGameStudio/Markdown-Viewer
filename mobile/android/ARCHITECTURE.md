# Android 아키텍처 결정 기록

기준일: 2026-08-25

## 결론

이 앱은 **Kotlin·Jetpack Compose 네이티브 셸 + APK 내부의 제한된 WebView 렌더러**로 개발한다. Wails v3를 그대로 사용하지 않는다.

Wails v3로 Android 앱을 만드는 것은 이제 기술적으로 가능하다. 공식 모바일 문서에 따르면 Android WebView와 `WebViewAssetLoader`를 사용하고, Go 코드를 NDK로 `libwails.so`에 컴파일하며, Storage Access Framework 폴더 열기 등도 제공한다. 다만 Wails 프로젝트가 모바일 지원을 아직 **experimental**로 분류하며 데스크톱 베타의 호환성 보장 범위에도 포함하지 않는다. 따라서 신규 Android 앱의 장기 기반으로 채택하기에는 현재 위험이 더 크다.

이 프로젝트는 데스크톱 Go 백엔드의 재사용보다 다음 Android 고유 기능의 품질이 더 중요하다.

- SAF 트리 권한의 획득·영구 보존·해제와 재귀 문서 탐색
- 창 크기와 회전·분할 화면에 즉시 반응하는 스마트폰/태블릿 UI
- Android 생명주기, 접근성, 뒤로 가기, 외부 인텐트
- WebView 원본·브리지·파일 접근을 직접 제한하는 보안 정책
- Play 배포, App Bundle, 서명, 백업 제외 정책

네이티브 셸은 이 기능을 Android API로 직접 제어한다. 반면 Markdown, Mermaid, 구문 강조, PDF.js처럼 웹 생태계가 강한 렌더링 부분만 로컬 WebView에 유지하므로, 전부 네이티브로 다시 만들 때의 비용도 피한다.

## 대안 비교

| 방식 | 장점 | 이 앱에서의 비용·위험 | 판단 |
| --- | --- | --- | --- |
| Kotlin + Compose + 로컬 WebView | Android API 직접 사용, 적응형 UI·접근성·SAF 제어, 기존 JS 렌더러 재사용 | Kotlin과 TypeScript 두 계층을 관리 | **채택** |
| Wails v3 모바일 | 데스크톱 Go 서비스와 웹 UI를 크게 공유, Android 빌드·SAF 기본 제공 | 모바일 experimental, Go 1.25·NDK·Gradle 계층 추가, Android 세부 동작에서 프레임워크 성숙도 위험 | 데스크톱 Go 코드 공유가 최우선일 때 재검토 |
| Capacitor | 기존 웹 앱을 빠르게 Android/iOS 컨테이너로 전환, 플러그인 API | 파일 트리·적응형 탐색 UI·WebView 보안에 결국 Kotlin 플러그인/커스텀 셸 필요 | 웹 UI 공유가 최우선인 앱에 적합 |
| React Native | Android/iOS UI와 TypeScript 로직 공유, 큰 생태계 | SAF와 고급 WebView 제어는 네이티브 모듈 필요, 현재 데스크톱 구조와 직접 공유 이점이 작음 | iOS 동시 개발이 확정될 때 후보 |
| Flutter | 일관된 크로스플랫폼 적응형 UI와 도구 | Dart UI 재작성, Mermaid·PDF.js는 다시 WebView에 넣게 됨 | Flutter 조직 역량이 이미 있을 때 후보 |
| Kotlin/Compose Multiplatform | Kotlin 비즈니스 로직·UI를 Android/iOS/desktop에 공유 가능 | Android 전용 SAF/인텐트/WebView는 플랫폼 구현이 계속 필요 | 향후 iOS가 확정되면 현재 구조에서 점진 도입 가능 |

## 현재 구조

```text
Compose UI
├─ 창 크기 분류: compact / medium / expanded / large
├─ SAF와 SMB 2/3 폴더 탐색, 최근 폴더, 즐겨찾기, 문서 기록
├─ 집중 모드, 가장자리 패널, DataStore 제스처 설정
├─ Media3 네이티브 영상 재생과 재생 위치
├─ 별도 무스크립트 WebView의 로컬 HTML 문서
└─ 생명주기와 문서별 표시 상태
        │ 제한된 메시지/데이터 경계
        ▼
로컬 WebView 렌더러
├─ Markdown + GFM + HTML 허용 목록 + 수식 + Mermaid + 코드 강조
├─ 이미지 확대·회전과 PDF.js 페이지·텍스트·링크 레이어
├─ 오픈소스 렌더러 기반 DOCX·PPTX 보기
└─ 다중 포인터·가장자리 입력을 현재 바인딩된 네이티브 동작으로 전달
```

WebView는 인터넷 서버가 아니라 `https://appassets.androidplatform.net`의 APK 자산만 로드한다. 선택한 SAF 트리의 문서만 네이티브 브리지를 통해 읽고, 직접 `file://`·`content://` 접근과 혼합 콘텐츠는 차단한다.

WebView 브리지는 문서 경로·크기·URL 종류를 검증하고 문서 상태, 렌더링한 목차 ID, 읽기 설정, 북마크, 클립보드·인쇄·HTML 저장 요청을 전달한다. 제스처 입력은 열거형으로 검증하며 Compose가 DataStore의 바인딩을 조회해 집중 모드, 탐색기, 상세 정보, 도구, 외부 앱 열기 중 하나를 실행한다. 영상은 WebView로 복사하지 않는다. SAF 문서는 `content://` URI를 Media3 `ExoPlayer`에 직접 넘기고, SMB 문서는 SMBJ의 임의 위치 읽기를 Media3 `DataSource`로 연결해 대용량 파일을 스트리밍한다.

Markdown 목차는 정규식으로 재추출하지 않고 최종 HTML의 ID·제목·깊이를 전달받는다. 문서 경로와 fragment를 분리한 탐색 기록, 비동기 이미지·도식의 크기를 추적하는 위치 복원, 영구 읽기 설정·세션·북마크가 웹과 네이티브를 연결한다. 원문 HTML은 파싱 후 허용 목록을 거치고, 본문 ID와 내부 링크에 같은 접두사 규칙을 적용한다. Windows 절대경로를 모바일 권한 경계에 추가하지 않는다.

SMB 연결은 SMBJ 기반의 읽기 전용 저장소 어댑터다. 저장 계층은 서버 주소·계정·암호를 가진 `SmbServerProfile`과 공유·하위 경로를 가진 `SmbFolderLocation`을 1:N으로 분리한다. 문서 URI의 authority에는 폴더 위치 ID만 넣고 위치에서 서버 프로필을 역참조하므로 자격 증명이 노출되지 않는다. 이전의 단일 연결 레코드는 스키마 v2로 원자적으로 변환하고, 최근 폴더와 즐겨찾기를 보존하기 위해 기존 연결 ID를 새 위치 ID로 유지한다.

암호는 Android Keystore AES-GCM으로 암호화한다. 복호화 실패를 빈 비밀번호나 게스트 로그인으로 취급하지 않고 `다시 로그인 필요` 상태로 구분한다. 연결 서명은 기본으로 요구하고 SMB 3 암호화는 서버별 선택 사항이다. Rapid7 SMBJ-RPC의 SRVSVC `NetrShareEnum`으로 파일 공유를 검색하되 RPC가 거부되면 사용자가 공유 이름을 직접 입력할 수 있다. 폴더 선택기는 선택한 현재 디렉터리만 지연 조회하고, 문서 트리를 연 뒤에는 기존 읽기 전용 렌더링 경계를 그대로 사용한다. 외부 앱 전달은 SMB 파일을 앱 캐시에 한시적으로 복사한 뒤 비공개 `FileProvider` URI에 일회성 읽기 권한을 부여한다.

SMB 서버 허브는 폭 720dp 이상에서 서버/폴더 2열 list-detail, 그보다 좁은 창에서 서버 가로 목록/폴더 세로 목록으로 전환한다. Android 17(API 37)에서는 `ACCESS_LOCAL_NETWORK` 런타임 권한을 SMB 진입 시 요청하며, 서버 상태를 백그라운드에서 주기적으로 조회하지 않는다.

DOCX·PPTX는 네이티브 계층에서 ZIP 구조와 크기 제한을 먼저 검증한 뒤 각각 Apache-2.0 라이선스의 `docx-preview`, `@aiden0z/pptx-renderer`로 렌더링한다. 구형 DOC·PPT는 외부 앱으로만 연다. HTML은 이 브리지 WebView와 분리하고 JavaScript를 완전히 끈 채 CSP와 SAF 리소스 경계를 적용한다.

## 오프라인 보관과 전송

`OfflineStore`는 Android/SMB에 의존하지 않는 동기화 엔진이다. `OfflineRemoteSession`의 목록·stat·읽기 스트림을 받아 `filesDir/offline-content/<collection-id>/`에 불변 콘텐츠 객체를 저장한다. 상대 경로, 종류, 크기, 서버 수정 시간, 객체 이름은 별도 `offline-index/<collection-id>/`의 버전 있는 바이너리 목록으로 유지한다. 파일 시스템의 원자적 move와 fsync를 사용하고, `snapshot`은 완료 보관본, `pending`은 재시도 체크포인트다. 불완전한 `.part`는 문서 트리에 노출하지 않는다.

SMB 세션은 한 폴더 전송 동안 재사용하고 원격 파일을 쓰기/삭제 모드로 열지 않는다. 선택한 루트 내부의 지원 파일과 리소스만 수집하며 대소문자 충돌, 파일/디렉터리 충돌, 경로 이탈과 reparse point를 거부한다. 변경 파일은 목록·전송 전·전송 후 크기와 수정 시간을 검사한다. 원격 삭제는 로컬로 전파하지 않으며, 메타데이터를 유지한 내용 변경은 사용자가 `전체 다시 받기`로 갱신한다.

`OfflineRepository`는 완료 목록만으로 가상 폴더 트리를 재구성한다. leaf는 콘텐츠 디렉터리에만 한정된 비공개 `FileProvider`의 읽기 URI로 노출하고, 로컬 폴더 URI는 `offline-folder://<id>`를 사용한다. 기존 SAF 스트림·검증·WebView 리소스 경계와 Media3를 재사용한다. Markdown/HTML 상대 참조는 보관 목록의 원래 상대 경로로 해석하며 오프라인 열기는 SMB 계층을 호출하지 않는다.

`OfflineTransfers`는 앱 프로세스 수명의 단일 전송 소유자다. `OfflineTransferService`가 사용자 요청에 한해 `dataSync` 포그라운드 전송, 진행 알림, 취소, 제한 시간 있는 partial wake lock을 제공한다. 서비스는 부팅/예약 시작이나 자동 재시작을 하지 않고, Android 15 이상의 `onTimeout`에서 즉시 종료하고 취소를 요청한다. 대규모·예약 전송을 추가할 때는 API 34+ UIDT JobScheduler 및 예약 작업 정책을 별도로 확장해야 한다.

비밀번호는 전송 중 메모리에서만 참조한다. 디스크의 소스 정보에는 서버 프로필 ID, 공유·폴더 경로, 서버 계정/접속 옵션의 SHA-256 식별값만 저장하고 평문 암호는 저장하지 않는다. 서버 프로필을 다른 서버/계정으로 바꾸면 기존 보관본에 새 서버 데이터를 섞지 않고 재등록을 안내한다. 단일 파일 다운로드는 먼저 내부 임시 파일로 검증한 뒤 ACTION_CREATE_DOCUMENT의 새 URI로 내보내며 중단된 내보내기는 다음 프로세스 시작 시 정리한다.

첫 버전 범위는 단일 파일 저장, 폴더 보관, 수동 증분/강제 동기화, 취소·파일 단위 재시도, 보관함과 삭제다. 양방향 동기화, 원격 삭제 미러링, 자동 동기화, 다운로드 도중의 바이트 단위 이어받기는 포함하지 않는다.

- [Android 앱 전용 저장소](https://developer.android.com/training/data-storage/app-specific)
- [Android 문서 저장 위치 선택](https://developer.android.com/training/data-storage/shared/documents-files)
- [dataSync 포그라운드 서비스](https://developer.android.com/develop/background-work/services/fgs/service-types#data-sync)
- [포그라운드 서비스 제한 시간](https://developer.android.com/develop/background-work/services/fgs/timeout)

## 적응형 UI 기준

기기 모델이나 “phone/tablet” 문자열을 사용하지 않고 현재 창의 dp 크기로 결정한다.

| 현재 창 | UI |
| --- | --- |
| 폭 600dp 미만 또는 높이 480dp 미만 | 탐색기/문서 단일 화면 전환 |
| 폭 600–839dp | 260dp 탐색기 + 문서 |
| 폭 840–1199dp | 300dp 탐색기 + 문서 |
| 폭 1200dp 이상 | 320dp 탐색기 + 문서 + 280dp 목차 |

이 방식은 폴더블, 태블릿의 세로/가로 회전, 데스크톱 창 모드와 분할 화면도 별도 기기 목록 없이 처리한다.

## Wails v3 재검토 조건

다음 조건이 함께 만족되면 Wails v3 모바일 전환을 다시 비교한다.

1. 공식 문서에서 Android가 experimental을 벗어나 호환성 정책에 포함된다.
2. 현재 데스크톱 Go 서비스의 공유 가치가 Kotlin 네이티브 통합 비용보다 커진다.
3. SAF 영구 폴더 권한, 렌더 프로세스 복구, Android 17 대상 빌드, AAB 서명을 실제 기기와 Play 내부 테스트에서 통과한다.
4. 스마트폰/태블릿 적응형 UI와 접근성 테스트 결과가 현재 Compose 구현 이상이다.

## 공식 참고 자료

- [Wails v3 상태](https://v3.wails.io/status/)
- [Wails v3 모바일 개요](https://v3.wails.io/guides/mobile/)
- [Android 창 크기 클래스](https://developer.android.com/develop/adaptive-apps/guides/use-window-size-classes)
- [Android list-detail 적응형 레이아웃](https://developer.android.com/develop/adaptive-apps/guides/list-detail)
- [Android Storage Access Framework](https://developer.android.com/guide/topics/providers/document-provider)
- [WebView 로컬 콘텐츠 보안 로딩](https://developer.android.com/develop/ui/views/layout/webapps/load-local-content)
- [Capacitor 공식 개요](https://capacitorjs.com/docs)
- [Kotlin Multiplatform 개요](https://www.jetbrains.com/kotlin-multiplatform/)

## 출시 전에 남은 결정

구현 선택과 개발 환경 준비는 완료되어 있다. 다음 항목은 제품 소유자의 값 없이는 확정할 수 없다.

- 영구 application ID(현재 임시값 `com.example.markdownviewer`)
- 스토어 표시 이름, 아이콘, 색상과 브랜드
- 릴리스 업로드 키 생성·보관·백업 방식
- 버전 정책, 개인정보처리방침 URL, Play Console 계정/배포 트랙
