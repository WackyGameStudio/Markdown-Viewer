# Android Markdown 뷰어 수정 결과

> Mermaid 글자 누락의 후속 수정과 최신 APK는 [모바일 Mermaid 수정 결과](2026-09-07-mobile-mermaid-label-fix.md)에 있다. 아래 APK·검증 수치는 초기 수정 시점의 기록이다.

2026-09-07. [수정 전 분석](2026-09-07-mobile-markdown-compatibility.md)의 M01–M09와 추가 읽기 기능을 Android 앱에 반영했다. PC 프런트엔드와 별도로 모바일 웹 렌더러, Kotlin 문서 상태, Android 브리지와 수신 인텐트를 수정했다.

## APK

- `설치용 디버그 APK`: **84.51 MiB**, 88,611,236 bytes.
- Android 최소 API 28, 대상 API 37. 디버그 서명 빌드이며 스토어 배포용 릴리스는 아니다.
- SHA-256: `78E7DCF3B2163DE272F47C29171B76D75DE4858E74DE6A9F4785889F0C35575E`
- 검증에는 별도의 Android 17/API 37 에뮬레이터를 사용했다. 연결된 사용자 태블릿에는 설치하지 않았다.

## 분석 항목별 수정

| 항목 | 반영한 동작 | 검증 근거 |
| --- | --- | --- |
| M01 수동 앵커·HTML | `<a id="s02"></a>`, `name` 앵커, `br`, `details/summary`, HTML 이미지 크기, 표 셀 병합, `sub/sup/kbd/mark`를 처리한다. HTML 주석은 숨기고 코드 속 HTML은 원문으로 표시한다. ID와 fragment를 같은 규칙으로 연결한다. | 웹 회귀 테스트와 실제 Android WebView에서 수동 앵커 이동 확인. 브라우저에서 `mdv-s02` 포커스·스크롤 1795 확인. |
| M02 목차 불일치 | 웹이 최종 렌더링한 `{id, text, level}`을 전달하고 네이티브가 ID로 이동한다. 정규식과 제목 순번에 의존하던 처리를 제거했다. 현재 절 표시와 하위 목차 접기도 추가했다. | Setext·인용 제목·서식·중복·코드·주석 사례 검증. Android에서 `mdv-setext-title`, `mdv-quoted-title`, `mdv-destination` 확인. |
| M03 파일 간 절 이동 | 파일 경로와 fragment를 분리해 문서 선택·웹 payload·탐색 기록에 보존한다. 같은 파일의 절 이동도 기록하며 뒤로 가면 이전 위치로 돌아간다. PDF의 `#page=N`도 초기 페이지로 전달한다. | Android에서 `other.md#dest` 이동과 뒤로 가기 확인. PDF 페이지 파싱은 웹 테스트로 확인. |
| M04 늦은 콘텐츠와 위치 복원 | 이미지·도식의 크기가 변하면 복원 위치를 다시 적용한다. 초기의 잘린 0을 저장하지 않으며 사용자 스크롤·터치·키 입력이 들어오면 보정을 멈춘다. 앵커 위쪽 콘텐츠가 커질 때도 목표 절을 유지한다. | 지연 이미지 로딩 전 저장값 1000 유지, 로딩 후 실제 스크롤 1000 확인. 앵커 위치 변화와 사용자 조작 중단 회귀 테스트 추가. |
| M05 새로고침 | 현재 문서, 탐색 기록과 위치를 유지하면서 폴더·문서를 다시 읽는다. 선택적으로 전경에서 로컬 문서의 크기·수정 시각을 확인한다. | Android에서 새로고침 후 파일·스크롤 유지 및 공유받은 로컬 문서 변경 반영 확인. |
| M06 이미지 | 배지는 같은 문단에 나란히 표시하고 HTML의 숫자형 width/height를 전달한다. 리소스 주소에 SVG fragment를 보존한다. 확대 가능한 이미지에 키보드 포커스와 Enter/Space 동작을 추가했다. | 브라우저에서 배지 두 개의 Y 좌표 327.39 일치. HTML 이미지 60×14, 위키 이미지 120×28, 키보드 확대 검증. |
| M07 파일명·링크 | 인코딩된 확장자와 문자 `%`, `.markdown/.mdown`, AVIF/ICO, `.xhtml`, `tel:`을 처리한다. SAF 파일은 정확한 대소문자 경로로 조회하며 SMB는 모호하지 않을 때만 대소문자 무시 조회를 허용한다. 미지원 링크에는 안내를 표시한다. | 웹 링크 테스트와 네이티브 경로 정규화 테스트 통과. 실제 전화 앱 실행이나 AVIF/ICO의 기기별 디코더 호환성까지 검사한 것은 아니다. |
| M08 Mermaid | 도식을 `pre` 단계에서 분기해 중첩 코드 블록을 없앴다. 렌더링을 직렬화하고 정리된 SVG를 삽입한 뒤 상호작용을 연결한다. 오류·취소·툴팁 정리를 처리한다. | 정상/오류 도식, SVG 필터링, 바인딩·툴팁 정리 테스트 통과. 브라우저에서 툴팁 표시와 제거 확인. |
| M09 인코딩 | SAF·SMB 읽기에 공통 디코더를 적용했다. UTF-8, BOM이 있는 UTF-16, 일부 BOM 없는 UTF-16, CP949/MS949를 처리하며 읽기 설정에서 인코딩을 직접 선택할 수 있다. | 디코더 단위 테스트 5개 통과. Android에서 CP949 한글 제목과 본문 확인. |

## 추가된 읽기 기능

- 기본 문법: GFM, 수식, GitHub 알림 인용문, YAML frontmatter 숨김, 정의 목록, 이모지 별칭, 문서 내 `[TOC]`/`[[toc]]`, 제목의 `{#custom}`.
- 선택적 확장 문법: 위키 링크·이미지, `==강조==`, 위·아래 첨자. `읽기 설정 → 확장 문법`에서 켠다.
- 문서 내 찾기: 본문 하이라이트, 결과 수와 이전/다음, 접힌 내용 펼침, 외부 키보드 Ctrl/Cmd+F.
- 탐색기: 파일명 필터와 폴더 Markdown 본문 검색. 결과를 열면 문서 찾기로 검색어를 전달한다.
- 읽기 설정: 문서 테마, 글자 크기, 줄 간격, 코드 줄바꿈, 인코딩과 로컬 변경 확인. 설정을 저장한다.
- 코드 복사: Android 클립보드와 연결한다.
- 문서·절 북마크 및 마지막 문서·읽기 위치 저장. 위치는 100개, 북마크는 200개까지 보관한다.
- 개별 파일 열기, 다른 앱의 파일 보기·공유 인텐트와 공유 텍스트 받기.
- HTML 내보내기: 수식 폰트와 허가된 로컬 이미지를 포함하고, 스크립트를 제외한 독립 HTML을 만든다. Android 저장 위치 선택기를 연결했다.
- 인쇄/PDF 저장: Android 인쇄 화면을 연결하고 인쇄용 문서 레이아웃을 적용했다. 언어 설정용 Context 때문에 인쇄 서비스가 Activity를 찾지 못하던 종료 오류도 수정했다.

스마트폰에서는 상단 **더 보기 → 파일 열기 / 문서 북마크**로 접근한다. Markdown 본문 위의 **찾기 / 읽기 설정 / 북마크 / 내보내기**가 새 읽기 도구다. 폴더 본문 검색은 탐색기 파일명 입력 옆 검색 버튼에서 연다.

## 최종 검증

| 검증 | 결과 |
| --- | --- |
| 모바일 웹 `npm test` | **22개 통과**, 4개 테스트 파일 |
| TypeScript + Vite production build | 통과, 최신 번들을 APK 자산에 반영 |
| Android `testDebugUnitTest` | **48개 통과**, 13개 테스트 묶음, 실패/오류 0 |
| Android `lintDebug` | 통과, 오류 0. 기존 의존성·오프라인 코드 등의 경고 14개와 권고 1개는 남음 |
| Android `assembleDebug` / `assembleDebugAndroidTest` | 통과 |
| 실제 WebView·문서 상태 통합 테스트 | **2개 통과**: 목차·수식·앵커·파일 이동·뒤로 가기·새로고침·본문 검색·북마크·CP949·새 ViewModel에서 복원, 수신 파일·클립보드·변경 확인·인쇄 화면 |
| Android 기본 화면 테스트 | **3개 통과**: 탐색기·설정·오프라인 보관함. 스마트폰 설정 메뉴 경로와 새 파일/북마크 항목도 확인 |
| 렌더링 비교 | **39개 사례 × 기본/확장 모드 = 78회**, 렌더링 예외 0 |
| `npm audit --omit=dev` | 알려진 production 취약점 0 |
| `git diff --check -- mobile/android` | 통과 |

[렌더링 결과 JSON](2026-09-07-mobile-markdown-fixed-results.json)에 입력·렌더링 HTML·제목 ID가 있다. [실제 Android 테스트 소스](../../mobile/android/app/src/androidTest/java/com/example/markdownviewer/MarkdownReaderDeviceTest.kt)와 [기본 화면 테스트](../../mobile/android/app/src/androidTest/java/com/example/markdownviewer/MarkdownViewerLaunchTest.kt)는 재실행할 수 있도록 저장했다.

브라우저의 390px 테스트 영역에서는 본문 폭/스크롤 폭 **390/390**, 긴 표의 가로 스크롤은 표 내부에만 생기는 것을 확인했다. 독립 HTML 약 **1.48MB**를 다시 열어 수식 2개, 포함된 로컬 이미지 2개, 펼쳐진 상세 영역, 스크립트 0개를 확인했다. 브라우저 검증은 실제 모바일 컴포넌트를 사용하되 네이티브 브리지를 테스트용으로 바꾼 결과다.

## 범위와 제약

- 이번 기기 검증은 Android 17 에뮬레이터와 격리된 FileProvider·오프라인 문서로 수행했다. 실제 SMB 서버, 사용자 SAF 제공자, 태블릿·TalkBack·구형 WebView까지 실행 검증하지 않았다. 위치 영구 저장은 새 ViewModel로 재로딩해 확인했고 OS의 프로세스 강제 종료까지 재현하지 않았다.
- 인쇄는 실제 시스템 인쇄 화면 호출까지 확인했다. PDF 파일 저장 완료와 물리 프린터 출력, Android 저장 선택기를 통한 HTML 파일 저장 완료는 이번 자동 검증에 포함되지 않았다.
- 개별 파일에 부여된 권한만으로는 옆 파일·이미지를 읽을 수 없다. 여러 문서의 상대 링크를 사용할 때는 해당 폴더를 열어야 한다. 일시 공유 권한·캐시 파일은 제공 앱이나 OS가 회수할 수 있다.
- 로컬 변경 확인은 기본 꺼짐이며 앱이 보이는 동안 약 2.5초 간격으로 메타데이터를 확인한다. SMB·불변 오프라인 보관본에는 적용하지 않는다. 메타데이터를 바꾸지 않는 수정은 수동 새로고침이 필요하다.
- 폴더 검색은 Markdown 최대 500개·결과 200줄·누적 본문 약 16M자 범위다. 2MB 초과 메타데이터의 파일은 건너뛰며 파일 사이에서 10초 경과를 검사하므로 느린 제공자의 개별 읽기 시간이 추가될 수 있다.
- Markdown 읽기는 48MiB/12Mi자, HTML 내보내기는 40M자로 제한한다. HTML의 원격 이미지는 원격 URL로 남는다.
- 웹 빌드의 500kB 초과 청크 경고는 남아 있다. 주 번들은 약 1.69MB이며 Mermaid·Office 등의 기능은 별도 청크로 로드한다.

## 구현 참고

HTML 인쇄는 [Android WebView 인쇄 안내](https://developer.android.com/training/printing/html-docs)에 따라 `PrintManager`와 `createPrintDocumentAdapter`로 연결했다. 앱 언어는 Activity의 서비스 Context를 보존하면서 [구성 재정의 API](https://developer.android.com/reference/android/view/ContextThemeWrapper#applyOverrideConfiguration(android.content.res.Configuration))로 적용한다. 개별 파일 열기와 HTML 저장은 [Storage Access Framework](https://developer.android.com/training/data-storage/shared/documents-files)를 사용한다.
