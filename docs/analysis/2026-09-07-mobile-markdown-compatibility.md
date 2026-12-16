# Android Markdown 뷰어 호환성 분석

> 이 문서는 수정 전 기준선이다. 이후 Android 구현과 검증은 [모바일 수정 결과](2026-09-07-mobile-markdown-fixes.md)에 정리했다.

2026-09-07. PC 수정 후 Android의 **Markdown 읽기·문서 탐색·관련 네이티브 연결**을 같은 기준으로 분석했다. Android 제품 소스와 의존성은 변경하지 않았다. 이 분석은 영상·Office·SMB 전체 구현에 대한 종합 감사를 의미하지 않는다.

우선 수정할 부분은 **수동 앵커/HTML, 네이티브 목차와 실제 제목의 불일치, 다른 파일의 절 이동, 늦게 로드되는 콘텐츠가 있는 문서의 위치 복원**이다. PC의 변경이 모바일에 자동으로 적용되는 구조는 아니다.

## 검증 방법

- 실제 `viewer-web/src/viewer.tsx`의 Markdown 컴포넌트로 PC 분석과 동일한 39개 사례를 렌더링했다. [모바일 렌더링 JSON](2026-09-07-mobile-markdown-results.json)에 원문·HTML·제목 ID가 있다.
- 실제 Kotlin `MarkdownViewerViewModel.extractToc()`와 `SafDocumentRepository.normalizeReference()`를 Gradle 단위 테스트에서 호출해 **목차 9개·경로 5개 사례**를 기록했다. [네이티브 함수 결과](2026-09-07-mobile-native-results.json).
- 실제 모바일 웹 컴포넌트를 390px 폭·620px 높이의 테스트 영역에서 실행해 앵커, 표, 배지, Mermaid, 지연 이미지 복원을 확인했다. Android 브리지만 테스트용으로 대체했다. **실제 Android WebView나 휴대전화에서 실행한 결과와는 구분한다.**
- 모바일 웹 테스트 **5개 통과**, TypeScript 검사 통과. Android 기존 단위 테스트 41개와 분석용 1개를 함께 실행해 **42개 통과**, 실패/오류 0건.
- 현재 설치된 모바일 production 의존성에 대한 `npm audit --omit=dev`: 알려진 취약점 0건. 모바일 잠금 파일은 갱신하지 않았다.
- 재현 도구는 저장소에서 무시하는 `manual-test/markdown-comparison-20260907`에 있다. 분석용 Kotlin 테스트는 임시 Gradle init script로만 주입했다.

## PC 수정 전보다 이미 나은 부분

| 기능 | 모바일의 현재 상태 |
| --- | --- |
| 제목 자동 앵커 | `rehype-slug`가 이미 사용된다. 기본 제목·한글·중복 제목 ID가 생성된다. 브라우저에서 `#target` 클릭 후 스크롤 **0→1814** 확인. |
| 기본 Markdown/GFM | 표·정렬·작업 목록·취소선·참조 링크·각주·강제 줄바꿈·코드 강조 지원. 39개 사례에 렌더링 예외는 없었다. |
| 일반 코드 펜스의 목차 제외 | Kotlin 추출기에 펜스 제외 처리가 이미 있다. 보통의 세 백틱 사례는 정상이다. 다만 아래 예외에서 실제 파서와 어긋난다. |
| Mermaid 비동기 오류 | Promise `.catch`, 취소 플래그, 오류 표시, `suppressErrorRendering`, 200,000자 제한이 있다. 잘못된 도식의 오류와 뒤의 문단을 실제 화면에서 확인했다. |
| 넓은 표 | 표 자체에 `display:block; max-width:100%; overflow:auto`가 있다. 본문 폭/스크롤 폭 **375/375**, 표 폭/스크롤 폭 **339/1153**로 가로 넘침이 표 안에 머물렀다. |
| 문단 간격 | PC의 전체 margin 초기화 문제와 다르다. 문단의 기본 간격이 유지된다. |
| 읽기 설정·제스처 | 시스템 밝은/어두운 테마, 본문 폭, 선택적 핀치 글자 크기, 집중 모드·패널 제스처가 이미 있다. |
| 문서별 표시 상태 | 실행 중 문서별 스크롤·글자 배율을 보관한다. 이미지/PDF 등에도 표시 상태가 있다. 재실행 영구 복원과는 다르다. |
| 로컬 이미지 쿼리 | 네이티브 경로 정규화가 쿼리와 fragment를 제거하므로 `image.svg?raw=1`의 파일 경로는 올바르게 해석된다. SVG 내부 fragment 전달 문제는 별개다. |

## 확인한 문제와 우선순위

### M01. 수동 앵커와 Markdown 안 HTML — 높음

`<a id="s02"></a>`가 문자열로 표시되고 실제 목적지가 생기지 않는다. `name` 앵커도 같은 처리다. 테스트에서 `document.getElementById('s02')`는 없었고 링크를 눌러도 스크롤은 0이었다.

`<br>`, `details/summary`, HTML 이미지와 크기 속성, HTML 표, `sub/sup/kbd/mark`, HTML 주석 역시 전용 의미로 처리되지 않는다. 별도의 HTML 파일 뷰어가 있어도 **Markdown에 포함된 HTML**에는 적용되지 않는다.

원인: [Markdown 렌더러 플러그인 설정](../../mobile/android/viewer-web/src/viewer.tsx#L139)에 raw HTML 파싱/허용 목록 처리가 없다. 현재 img 분기도 src·alt만 전달하므로 HTML 지원을 추가할 때 width·height 전달을 함께 고쳐야 한다. PC와 같은 안전한 HTML·ID 정책을 공통 문법 계층에 적용하는 것이 적절하다. Android의 별도 HTML WebView에 설정된 브리지·스크립트 제한은 유지해야 한다.

### M02. 목차와 실제 제목 목록 불일치 — 높음

네이티브는 정규식으로 제목을 뽑고 `headingIndex = result.size`를 붙인다. 웹은 실제 렌더링된 모든 `h1~h6`의 같은 번째 원소로 이동한다. 제목 하나가 누락되거나 가짜 제목이 하나 들어가면 **이후 항목도 잘못된 제목으로 이동하거나 아무 반응이 없게 된다.**

| 입력 상황 | 실제 Kotlin 결과 | 실제 본문/영향 |
| --- | --- | --- |
| Setext 제목 다음 `## Real target` | `Real target`의 index가 0 | 본문은 `Setext title`이 0, `Real target`은 1. 목표 항목이 첫 제목을 가리킴. |
| `> ## Quoted` 다음 일반 제목 | 인용문 제목 누락, 다음 제목 index 0 | 실제 본문에 인용문 제목이 있어 인덱스가 밀림. |
| 공백 4개 뒤 `# Code` | 코드 줄을 제목으로 등록 | 실제 본문은 코드 블록. 다음 실제 제목 index가 범위를 벗어날 수 있음. |
| 백틱 4개 펜스 안의 백틱 3개 | 짧은 펜스를 닫힘으로 오인 | 코드 속 `# Inside code`가 등록되고 실제 뒤의 제목이 빠지는 사례 확인. |
| 빈 ATX 제목 `#` | 제목 누락 | 렌더러의 빈 h1 때문에 이후 항목 인덱스가 밀림. |
| HTML 주석 안 `# Hidden comment` | 주석 안 텍스트를 제목으로 등록 | 실제 본문에는 대응 h1이 없음. |
| 서식·엔티티를 포함한 ATX 제목 | 서식 기호·엔티티를 그대로 목차 문자열에 포함 | 화면 제목은 `Bold & code`. 목차 표시가 원문 표식으로 남음. |
| 같은 일반 제목 두 개 | index 0, 1 | 이 경우는 올바르다. 모바일의 모든 중복 제목 이동이 실패하는 것은 아니다. |

근거: [Kotlin 목차 추출](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L943), [웹의 index 이동](../../mobile/android/viewer-web/src/bridge.ts#L147), [HeadingRequest](../../mobile/android/app/src/main/java/com/example/markdownviewer/web/DocumentWebView.kt#L40).

권장 수정: 웹에서 최종 렌더링한 `{id, text, level}`을 네이티브에 전달하고 ID로 이동한다. Kotlin 정규식을 계속 늘리는 방식은 문법 차이를 남긴다.

### M03. 다른 파일의 fragment가 유실됨 — 높음

웹은 `other.md#section` 전체를 Android 브리지에 전달한다. 하지만 네이티브 정규화 결과는 `docs/other.md`뿐이고 이후에는 `DocumentNode`만 선택한다. `ViewerPayload`와 네이티브 탐색 상태에도 fragment 필드가 없다. 따라서 파일은 열리더라도 지정한 절로 이동할 수 없다. `manual.pdf#page=3` 같은 참조의 페이지 정보도 같은 경로에서 유실된다.

근거: [참조 탐색](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L478), [정규화](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/SafDocumentRepository.kt#L173), [웹 payload](../../mobile/android/viewer-web/src/bridge.ts#L32). 실제 네이티브 함수 호출에서도 `./other.md#section → docs/other.md`였다.

수정 시 파일을 찾는 경로와 표시할 절/페이지를 분리하고, 새 문서 렌더링 완료 후 이동해야 한다. 같은 문서의 자동 제목 앵커가 동작하는 사실과 구분해야 한다.

### M04. 지연 이미지가 있는 문서의 위치 복원 실패 — 높음

복원을 한 번의 `requestAnimationFrame`에서 현재 `scrollHeight`로 잘라 적용한다. 이미지·Mermaid가 늦게 커지면 다시 복원하지 않는다. 초기 effect는 실제 복원이 끝나기 전에 0 위치를 저장할 수도 있다.

실제 모바일 컴포넌트에 저장 위치 1000과 높이 2400px인 지연 이미지를 제공한 결과:

| 시점 | 문서 스크롤 높이 | 실제 scrollTop |
| --- | ---: | ---: |
| 이미지 로딩 전 | 620 | 0 |
| 이미지 로딩 후 | 2702 | **0** |

브리지에 저장된 값도 `{"kind":"markdown","scrollTop":0,"fontScale":1}`이었다. [복원·저장 effect](../../mobile/android/viewer-web/src/viewer.tsx#L99)를 콘텐츠 크기 변화·사용자 조작과 함께 처리해야 한다. 이 재현은 브라우저에서 Android의 실제 웹 컴포넌트를 사용한 결과이며 기기에서 재검증할 필요가 있다.

### M05. 새로고침이 현재 문서와 기록을 초기화함 — 중간

`refreshFolder()`는 폴더를 다시 여는 함수에 연결돼 있다. SAF 경로의 `openFolder()`는 `activeDocument`, Markdown, 목차를 지우고 성공 시 history도 비운다. SMB/오프라인 재열기 경로도 현재 문서를 다시 선택하는 처리가 없다. 현재 문서 내용만 갱신하면서 읽던 상태를 보존하는 동작과 다르다. 파일 변경 자동 감지도 찾지 못했다.

근거: [새로고침](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L211), [폴더 재열기 초기화](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L138). 소스에서 확인했으며 기기 UI 재현은 하지 않았다.

### M06. 배지 이미지, SVG fragment, 이미지 접근성 — 중간

- 이미지가 모두 블록으로 가운데 정렬된다. 동일 문단의 배지 두 개가 Y=239.14 / 285.14로 서로 다른 줄에 표시됐다. [이미지 CSS](../../mobile/android/viewer-web/src/styles.css#L194).
- 쿼리를 제외한 파일 읽기는 되지만 `image.svg#icon`의 `#icon`은 정규화 후 버려진다. 브리지의 `DocumentUrl.fromUri()`도 fragment를 다시 붙이지 않는다. 특정 SVG view/symbol을 지정한 문서의 의도를 보존하지 못한다. [리소스 브리지](../../mobile/android/app/src/main/java/com/example/markdownviewer/web/DocumentWebView.kt#L186).
- 확대 가능한 이미지에는 클릭 처리만 있고 키보드 포커스/Enter·Space 동작이 없다. 외부 키보드 접근을 보완할 여지가 있다. TalkBack의 실제 동작은 별도 확인이 필요하다. [이미지 컴포넌트](../../mobile/android/viewer-web/src/viewer.tsx#L200).

### M07. 파일명·확장자·링크 종류의 제한 — 중간

- `note%2Emd`는 네이티브에서 `note.md`로 풀 수 있지만 웹의 종류 판별이 먼저 실패해 클릭을 무시한다.
- 실제 네이티브 호출에서 `./100%.png`는 `URLDecoder` 오류로 null이 됐다. 활성 폴더 경로 자체는 다시 디코딩하지 않으므로 PC의 기존 A10과 동일한 원인이라고 볼 수는 없다.
- `.markdown`·`.mdown`은 웹/네이티브 양쪽에 없고 AVIF도 없다. ICO는 네이티브에서 숨김 리소스로만 분류된다.
- 웹은 `.xhtml`을 HTML로 분류하지만 네이티브 지원 목록은 `.html`·`.htm`뿐이다.
- 경로 인덱스는 [pathKey](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L940)에서 전부 소문자로 바뀐다. 대소문자만 다른 파일을 허용하는 SAF 제공자에서는 `A.md`와 `a.md`의 참조가 충돌할 가능성이 있다. 이는 소스에서 확인한 잠재 문제로, 해당 제공자에서 재현 검증이 필요하다.
- `tel:`은 브라우저 렌더링 결과에서 href가 빈 문자열이 됐다. 외부 링크 검사와 Android 브리지의 허용 목록에도 전화 링크가 없다.
- 지원하지 않는 종류를 웹 단계에서 누르면 안내 없이 반환한다. 지원되는 종류의 파일이 실제로 없을 때는 네이티브 오류 안내가 이미 있다.

근거: [웹 종류/외부 링크 판별](../../mobile/android/viewer-web/src/references.ts#L10), [네이티브 종류·경로 처리](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/SafDocumentRepository.kt#L159), [브리지 외부 scheme](../../mobile/android/app/src/main/java/com/example/markdownviewer/web/DocumentWebView.kt#L299).

SAF 선택 폴더 밖이나 Windows `file:`/UNC 경로를 그대로 허용하지 않는 것은 모바일의 권한 모델이다. PC의 절대경로 허용을 복사하는 방식으로 해결하면 안 된다.

### M08. Mermaid 상호작용과 코드 블록 구조 — 중간

Promise 오류 처리는 있지만 `render()` 결과의 `svg`만 사용하고 `bindFunctions`는 호출하지 않는다. 정상 도식의 노드에는 `title="Open documentation"`이 있는데도 hover 후 `.mermaidTooltip`은 0개였다.

도식 div와 오류 pre를 `code` 컴포넌트에서 반환해서 둘 다 바깥 `pre` 안에 들어간다. 정상 도식과 오류 양쪽에서 이 중첩을 DOM으로 확인했다. 코드 블록 단위인 `pre`에서 도식을 분기하고 삽입 완료 후 허용된 상호작용을 연결하는 편이 적절하다. [Mermaid 분기](../../mobile/android/viewer-web/src/viewer.tsx#L159), [도식 렌더링](../../mobile/android/viewer-web/src/viewer.tsx#L230).

### M09. 텍스트 인코딩 — 중간

SAF와 SMB 모두 UTF-8 reader를 고정 사용한다. UTF-16·CP949 문서에 대한 자동 판별이나 선택 UI가 없다. PC에서 추가한 인코딩 변환은 모바일에 적용되지 않는다. [SAF 읽기](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/SafDocumentRepository.kt#L58), [SMB 읽기](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/SmbDocumentRepository.kt#L163). 실제 기기의 인코딩별 화면은 아직 확인하지 않았다.

## 추가 문법의 지원 공백

아래는 전용 처리가 없음을 39개 렌더링 사례로 확인했다. 모두가 CommonMark 필수 문법인 것은 아니므로 기본/확장 모드를 나누는 것이 좋다.

| 문법 | 모바일 현재 결과 |
| --- | --- |
| `$...$`, `$$...$$` | 달러 기호와 LaTeX 원문 표시 |
| `> [!NOTE]` 등 | 표식이 일반 인용문 문자열로 남음 |
| YAML frontmatter | 구분선과 Setext 제목처럼 해석될 수 있어 본문/목차에도 영향을 줌 |
| `[[문서]]`, `![[이미지]]` | 원문 표시 |
| 정의 목록 | 일반 문단 |
| `==강조==`, `^위첨자^`, `~아래첨자~` | 전용 표현 없음. 단일 tilde는 GFM 취소선으로 처리 |
| 이모지 별칭 | `:smile:` 원문. Unicode 이모지 자체는 표시 가능 |
| `[TOC]`, `[[toc]]` | 원문 표시 |
| 제목 `{#custom}` | 속성 문자열도 제목과 자동 slug의 일부가 됨 |

## 앱 사용성의 남은 기능

| 항목 | 확인 결과와 제안 |
| --- | --- |
| 문서 내 찾기 | 웹 검색 UI/하이라이트/이전·다음과 Android `findAllAsync` 연동이 없다. 모바일에서도 우선순위가 높다. |
| 파일명·폴더 본문 검색 | 트리의 지원 형식 필터는 있지만 사용자 검색 입력과 전체 내용 검색은 없다. |
| 코드 복사·줄바꿈 | 코드 강조는 있지만 복사 버튼과 줄바꿈 설정은 없다. |
| 읽기 설정 | 본문 폭·시스템 테마·선택적 핀치는 존재. 명시적 글자 크기/줄 간격/앱 테마 선택과 영구 저장은 부족하다. Markdown 핀치는 기본 비활성화다. |
| 개별 파일 열기·다른 앱에서 받기 | 폴더 선택은 `OpenDocumentTree`. Manifest에는 launcher intent만 있고 문서를 받는 ACTION_VIEW/ACTION_SEND 처리가 없다. 외부 앱으로 보내서 여는 기능과는 반대 방향이다. |
| 변환 내보내기·인쇄 | 기존 다운로드/오프라인 보관은 원본 파일 복사다. Markdown 렌더링 결과를 HTML/PDF로 내보내거나 인쇄하는 기능은 없다. |
| 목차 현재 절·하위 항목 접기 | 패널 열기/닫기는 존재하지만 목차 데이터에는 현재 ID가 없고 개별 제목 그룹 접기는 없다. |
| 문서·절 북마크 | 현재 북마크는 폴더 단위다. |
| 재실행 복원 | `documentViewStates`는 ViewModel의 메모리 map이다. 최근 폴더는 다시 열지만 마지막 문서·절·스크롤을 앱 프로세스 재시작 후 영구 복원하지 않는다. |

근거: [설정 자료형](../../mobile/android/app/src/main/java/com/example/markdownviewer/data/ViewerSettingsRepository.kt#L23), [상태 보관](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L114), [상태 저장/폴더 북마크](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerViewModel.kt#L581), [수신 intent](../../mobile/android/app/src/main/AndroidManifest.xml#L23), [원본 다운로드](../../mobile/android/app/src/main/java/com/example/markdownviewer/ui/MarkdownViewerApp.kt#L589).

## 권장 구현 순서

1. PC와 공통으로 쓸 **문법·HTML 허용 목록·제목 ID 처리**를 정하고 Android 브리지는 별도 어댑터로 유지한다. 수동 앵커와 HTML을 먼저 맞춘다.
2. 웹이 만든 목차를 네이티브에 전달하고 `headingIndex` 이동을 ID 이동으로 전환한다. fragment를 문서 선택 및 payload에 보존한다.
3. 비동기 콘텐츠의 위치 복원과 현재 문서 새로고침을 고친다. 스크롤 저장 시점·파일 교체·이미지/도식 로딩을 함께 검증한다.
4. 배지·SVG fragment·링크 판별·Mermaid 컨테이너/바인딩·인코딩을 보완한다.
5. 문서 찾기와 코드 복사를 추가하고, 확장 문법·검색·읽기 설정·세션 복원을 이어 적용한다.

수정 후에는 SAF, SMB, 오프라인 저장본에서 같은 테스트 문서를 열어야 한다. 특히 Android WebView 버전 차이, 실제 터치/외부 키보드, 앱 프로세스 종료 후 복원, 권한이 사라진 문서, 네트워크 이미지 지연을 기기에서 확인해야 한다. 이번 작업에서는 Android APK 설치나 실기기 조작을 진행하지 않았다.
