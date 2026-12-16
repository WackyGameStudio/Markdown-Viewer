# PC Markdown 뷰어 호환성 분석

> 이 문서는 수정 전 상태를 보존한 분석이다. 후속 구현과 검증 결과는 [PC 수정 결과](2026-09-07-pc-markdown-fixes.md)에 정리했다.

분석일: 2026-09-07. 대상: 현재 작업 폴더의 Windows/Wails용 소스. 기존 출시 EXE와 Android 버전의 동작은 이 결과에 포함하지 않는다.

현재 뷰어는 기본 Markdown과 GFM의 주요 문법을 읽을 수 있다. 가장 큰 개선 지점은 **HTML·앵커 호환성, 목차의 정확성, 문서 이동 상태 보존**이다. 이미 제공하는 목차·스크롤 복원·Mermaid 기능에도 재현 가능한 결함이 있다.

## 판단 기준과 검증 범위

Markdown에는 여러 방언이 있다. 이 문서는 CommonMark 문법, GitHub에서 흔히 쓰는 확장, 데스크톱 뷰어의 읽기 기능을 구분한다. 수식·위키 링크·자동 목차 지시어 같은 확장 전체가 모든 Markdown 뷰어의 필수 요건은 아니다. CommonMark 자체도 제목의 자동 앵커나 앱 검색 UI를 규정하지 않는다. 기본 문법의 범위는 [CommonMark 명세](https://spec.commonmark.org/0.31.2/), GFM 확장 범위는 [GFM 명세](https://github.github.com/gfm/)를 참고했다.

- 실제 `MarkdownDocumentViewer` 컴포넌트를 사용해 **39개 문법 사례**를 HTML로 렌더링했다. TypeScript만 메모리에서 변환했고 렌더러의 문법 처리 로직은 바꾸지 않았다.
- 실제 `extractTOC`, 문서 종류 판별, 로컬 경로 해석 함수를 실행했다.
- 실제 PC용 `App.tsx`와 CSS를 브라우저에서 실행했다. 파일 선택·파일 읽기 등 Wails 연결 부분만 별도의 테스트 문서로 대체했다.
- 브라우저에서는 목차 이동, 문서 전환, 각주로 이동, 표·이미지 배치, 파일 내용 갱신, Mermaid 오류를 확인했다.
- `npm test --prefix frontend`: 2개 테스트 파일, **18개 테스트 통과**.
- `go test -count=1 ./...`: 통과.
- 앱 구현 코드를 수정하거나 배포하지 않았다. 결과 문서와 재현 자료만 작성했다.

렌더링 원자료는 [39개 사례의 출력 JSON](2026-09-07-pc-markdown-results.json), 입력은 [문법 사례 모음](2026-09-07-pc-markdown-cases.md)에 있다. 로컬 재현 도구는 `manual-test/pc-markdown-audit-20260907/probe.mjs`와 `manual-test/pc-markdown-audit-20260907/server.mjs`에 남겼다. `manual-test/`는 저장소에서 무시하는 임시 검증 폴더다.

## 이미 지원하는 기능

| 기능 | 확인 결과 |
| --- | --- |
| 제목, 굵게, 기울임, 인라인 코드, 구분선 | 정상 HTML 생성 |
| 인용문, 중첩 목록, 번호 목록 | 정상. 시작 번호도 유지 |
| GFM 표와 열 정렬 | 정상. 넓은 표의 화면 배치는 별도 개선 필요 |
| 취소선 | 정상 |
| 작업 목록 `- [x]` / `- [ ]` | 체크 상태 표시 정상. 읽기 전용으로 비활성화된 것은 뷰어 용도에 부합 |
| URL·이메일 자동 링크 | 링크 생성 정상. 실제 외부 프로그램 연결은 이번 네이티브 실행 검증 범위 밖 |
| 참조형 링크 `[문서][ref]` | 정상 해석 |
| 각주 `[^one]` | 번호, 각주 본문, 돌아가기 링크 생성. 번호 클릭으로 본문 스크롤 `0 → 946` 확인. 돌아가기 링크의 실제 클릭 검증은 완료하지 않음 |
| 줄 끝 공백 두 개 / 줄 끝 백슬래시 줄바꿈 | `<br>` 정상 생성 |
| HTML 엔티티와 백슬래시 이스케이프 | 정상 |
| 코드 블록과 구문 강조 | JavaScript 강조 정상. 알 수 없는 언어도 원문 코드 표시 |
| Mermaid | 정상 flowchart 렌더링 확인. 오류·상호작용 처리에는 보완점 존재 |
| 로컬 이미지, 이미지 확대, 로컬 MD·이미지·PDF 링크 | 구현 존재. 이미지 표시는 테스트 화면에서도 확인. 경로의 예외와 링크의 절 위치 보존은 아래 항목 참조 |

일반 줄바꿈 하나가 화면에서 강제 줄바꿈으로 바뀌지 않는 것은 CommonMark의 soft break 처리다. 이것을 곧바로 미지원 버그로 볼 수는 없다. [CommonMark 줄바꿈 규칙](https://spec.commonmark.org/0.31.2/#soft-line-breaks)

## 우선 수정할 문법·탐색 문제

| 번호 | 우선도 | 기능 | 현재 동작과 영향 | 확인 방식 / 코드 |
| --- | --- | --- | --- | --- |
| A01 | 높음 | 수동 앵커 | `<a id="s02"></a>`가 글자로 표시되어 `#s02` 목적지가 생기지 않는다. `name`을 쓰는 HTML 앵커도 동일한 처리 경로다. | 렌더링·DOM 확인. [렌더러](../../frontend/src/components/MarkdownDocumentViewer.tsx#L31) |
| A02 | 높음 | 제목 자동 앵커 | `## Installation`에 ID가 없다. `[설치](#installation)` 같은 문서 내부 목차 링크가 작동하지 않는다. 한글 제목도 동일하다. | 렌더링·클릭 확인. [렌더러](../../frontend/src/components/MarkdownDocumentViewer.tsx#L41) |
| A03 | 높음 | 다른 MD 파일의 절로 이동 | `[설명](./other.md#s02)`에서 `#s02`를 제거하고 파일 경로만 넘긴다. 파일을 열어도 절 위치로 이동할 정보가 남지 않는다. | 실제 경로 함수 실행·코드 확인. [링크 처리](../../frontend/src/components/MarkdownDocumentViewer.tsx#L73), [탐색 대상 자료형](../../frontend/src/utils/documents.ts#L3) |
| A04 | 높음 | 문서 속 HTML | `<br>`, `<details>/<summary>`, `<img width=...>`, HTML 표, `<sub>/<sup>/<kbd>/<mark>`, HTML 주석이 태그 또는 주석 문자열로 보인다. | 6종 HTML 사례 렌더링, 일부 화면 확인. [플러그인 설정](../../frontend/src/components/MarkdownDocumentViewer.tsx#L33) |
| A05 | 높음 | 정확한 목차 추출 | 밑줄형 제목(Setext), 앞에 공백이 있는 제목, 인용문 안 제목은 본문에 렌더링되지만 목차에서 빠진다. 코드 블록 안 `# Fake heading`은 반대로 목차에 들어간다. | 실제 목차 함수·브라우저 확인. [추출 함수](../../frontend/src/App.tsx#L73) |
| A06 | 높음 | 정확한 목차 이동 | 굵게·코드·링크·엔티티가 포함된 제목, 닫는 `##`가 있는 제목은 원문과 화면 텍스트가 달라 이동에 실패한다. 같은 제목은 모두 첫 번째 제목으로 이동한다. | 실제 클릭·위치 확인. [이동 함수](../../frontend/src/App.tsx#L328) |
| A07 | 높음 | 문서별 스크롤 복원 | MD 문서를 읽다가 다른 MD를 열고 돌아오면 이전 위치를 잃는다. 재현 시 `scrollTop=861`이 복귀 후 `0`이 됐다. | 브라우저 확인. [저장 effect](../../frontend/src/App.tsx#L166), [복원 layout effect](../../frontend/src/App.tsx#L200) |
| A08 | 중간 | 현재 문서 새로고침 | Refresh folder는 파일 트리만 다시 읽는다. 열어 둔 파일을 수정한 뒤 버튼을 눌러도 본문이 갱신되지 않는다. 파일을 다시 선택하면 갱신된다. | 테스트 파일을 Version 1→2로 바꿔 확인. [새로고침](../../frontend/src/App.tsx#L244) |
| A09 | 중간 | 쿼리·fragment가 있는 로컬 이미지 | `![그림](./image.png?raw=1)` 또는 `./image.svg#icon`에서 suffix를 파일 경로에 포함한다. 파일 형식 판별·읽기가 실패한다. | 경로 함수·이미지 로딩 화면 확인. [이미지 해석](../../frontend/src/components/MarkdownImage.tsx#L61), [공용 해석기](../../frontend/src/utils/imagePaths.ts#L39) |
| A10 | 중간 | `%`가 들어간 실제 폴더명 | 실제 파일 경로까지 URL 디코딩한다. `D:\audit\100%\index.md`에서 상대 링크를 풀면 예외가 나고, 실제 폴더명 `literal%20folder`는 `literal folder`로 바뀐다. | 실제 함수 실행. [활성 파일 경로 해석](../../frontend/src/utils/imagePaths.ts#L31) |

GitHub의 제목 링크와 사용자 지정 앵커는 문서 탐색에 쓰이는 관례다. 이 프로젝트도 이 수준의 문서 호환성을 목표로 삼는 것이 적절하다. [GitHub 제목 링크·앵커 설명](https://docs.github.com/en/get-started/writing-on-github/getting-started-with-writing-and-formatting-on-github/basic-writing-and-formatting-syntax#section-links)

A04의 원인은 `react-markdown`의 기본 HTML 이스케이프 정책이다. 문법 파서 전체가 고장 난 상태는 아니며, 프로젝트가 지원할 HTML 범위가 아직 설정되지 않은 상태다. 앵커만 별도 처리하는 방법과 허용 태그·속성을 정해 HTML 호환성을 추가하는 방법이 있다. HTML을 허용할 때는 코드 블록 속 HTML이 계속 원문으로 보이도록 유지해야 한다. [react-markdown의 HTML 처리 설명](https://github.com/remarkjs/react-markdown#appendix-a-html-in-markdown)

### 목차 문제의 구체적인 재현

| 입력 | 본문 | 목차 / 클릭 |
| --- | --- | --- |
| `제목` 다음 줄 `====` | h1 생성 | 항목 누락 |
| 앞에 공백 두 개가 있는 `## 제목` | h2 생성 | 항목 누락 |
| 코드 블록 안 `# Fake heading` | 코드로 표시 | 잘못된 목차 항목 생성 |
| `## **Bold** and ` + 인라인 코드 | `Bold and code` 제목 | 원문 기호를 포함한 목차 항목. 클릭 후 scrollTop 0 유지 |
| `## A &amp; B` | `A & B` 제목 | 원문의 `&amp;`와 비교하므로 이동 실패 |
| `## Closing hashes ##` | `Closing hashes` 제목 | 목차에는 닫는 `##`가 남아 이동 실패 |
| `## Duplicate` 두 개 | 별개 제목 두 개 | 두 번째 목차 클릭 후 첫 번째 제목 top≈60px, 두 번째 top≈689px |

제목은 본문 파싱 결과에서 한 번 추출하고, 고유한 ID로 목차와 링크를 연결해야 한다. 별도의 원문 정규식과 제목 문자열 검색을 계속 보완하는 방식은 동일한 종류의 오류를 반복해서 만든다.

### 스크롤 복원 문제의 원인

문서를 바꾼 렌더에서 `useLayoutEffect`가 새 문서의 위치를 먼저 적용한다. 이후 이전 문서의 위치를 저장하는 `useEffect`가 실행되어 이미 바뀐 `scrollTop`을 이전 문서의 위치로 기록할 수 있다. 문서 전환 전에 현재 위치를 보존하고, 새 문서 내용이 렌더링된 뒤 그 문서의 위치를 복원하는 순서가 필요하다. 이미지·다이어그램이 늦게 커지는 경우도 복원 검증에 포함해야 한다.

## 표시 품질과 Mermaid의 보완점

| 번호 | 우선도 | 항목 | 확인 결과 / 코드 |
| --- | --- | --- | --- |
| D01 | 중간 | 문단 간격 | 전역 CSS가 margin을 0으로 만들고 본문 p 간격을 복구하지 않는다. 연속 문단의 bottom과 다음 top이 동일하고 margin은 0px였다. 빈 줄로 구분한 문단의 시각적 구분이 약하다. [전역 초기화](../../frontend/src/style.css#L1), [본문 스타일](../../frontend/src/App.css#L416) |
| D02 | 중간 | 같은 줄의 배지·작은 이미지 | 모든 `.markdown-image`가 `display:block`이다. 같은 문단의 두 배지가 각각 top≈249px, 301px에 놓였다. README의 가로 배지 모음이 세로로 늘어난다. [이미지 스타일](../../frontend/src/App.css#L513) |
| D03 | 중간 | 넓은 표의 가로 스크롤 | 표 전용 스크롤 컨테이너가 없다. 본문 폭 586px에서 테스트 표가 3264px로 늘었고, 본문 패널 전체 scrollWidth가 3324px가 됐다. 표를 읽으려고 이동하면 본문도 함께 가로 이동한다. [표 스타일](../../frontend/src/App.css#L493) |
| D04 | 중간 | 잘못된 Mermaid의 오류 표시 | `mermaid.render()`의 Promise 거부를 바깥의 동기 try/catch로 처리하고 있다. 잘못된 문법에서 의도한 `Mermaid Error` 안내가 나오지 않고, 비어 있는 다이어그램 영역과 별도의 오류 SVG가 관찰됐다. [Mermaid 렌더링](../../frontend/src/components/Mermaid.tsx#L26) |
| D05 | 중간 | Mermaid의 이벤트 연결 | 반환값에서 svg만 사용하고 `bindFunctions`를 호출하지 않는다. 이 단계가 필요한 tooltip·클릭 콜백의 연결이 빠져 있다. 코드와 공식 사용법으로 확인했으며, 모든 종류의 SVG 링크가 실패한다는 뜻은 아니다. [Mermaid 컴포넌트](../../frontend/src/components/Mermaid.tsx#L27), [공식 이벤트 연결 설명](https://mermaid.js.org/config/usage.html#binding-events) |
| D06 | 낮음 | 사이드바와 본문 겹침 | 탐색기 hover 시 300→450px, 목차 hover 시 250→400px로 확장되지만 레이아웃 공간은 그대로다. 화면에서 본문 제목 왼쪽이 가려지는 것을 확인했다. [탐색기 hover](../../frontend/src/App.css#L311), [목차 hover](../../frontend/src/App.css#L330) |

각주는 지원되지만 기본 `Footnotes` 제목과 스타일을 그대로 사용한다. 숨김 텍스트용 `sr-only` 스타일도 없다. 각주를 미지원 목록에 넣기보다는 읽기 스타일과 접근성 설명을 다듬을 대상으로 분류한다.

## 추가하면 유용한 확장 문법

다음 항목은 39개 렌더링 사례에서 전용 처리가 없음을 확인했다. 우선도는 주로 여는 문서 종류에 따라 결정하는 것이 적절하다.

| 기능 | 예시 | 현재 결과 | 도입 판단 |
| --- | --- | --- | --- |
| 인라인·블록 수식 | `$E=mc^2$`, `$$...$$` | 달러 기호와 LaTeX 문자열 표시 | 기술·학습 문서가 많으면 우선 도입 |
| GitHub 알림 블록 | `> [!NOTE]`, `> [!WARNING]` | 일반 인용문 안에 표식 문자열 표시 | README 호환성을 위해 권장 |
| YAML front matter | 문서 맨 앞 `---` 메타데이터 | 구분선과 큰 제목으로 렌더링될 수 있음 | 문서 생성기·노트 파일을 자주 열면 권장 |
| 위키 링크와 임베드 | `[[문서]]`, `![[이미지]]` | 원문 표시 | Obsidian류 문서를 지원할 때 선택 |
| 정의 목록 | `용어` 다음 줄 `: 정의` | 일반 문단 | 용어집·Pandoc류 문서에 선택 |
| 강조·위아래 첨자 확장 | `==중요==`, `x^2^`, `H~2~O` | 전용 의미 없음. `H~2~O`는 GFM의 취소선으로 처리 | 방언별 설정이 필요 |
| 이모지 별칭 | `:smile:` | 원문 표시 | 선택. 실제 Unicode 이모지 문자는 별개 |
| 본문 자동 목차 지시어 | `[TOC]`, `[[toc]]` | 원문 표시 | 사용하는 작성 도구에 맞춰 선택 |
| 제목 속성 문법 | `## 제목 {#custom}` | 중괄호 문자열까지 제목으로 표시 | Pandoc류 문서에 선택 |

GitHub는 수식을 지원하고, 알림 블록은 일반 blockquote에 추가된 확장으로 문서화한다. 둘은 기본 Markdown만 지원한다고 자동으로 구현되는 기능은 아니다. [GitHub 수식 설명](https://docs.github.com/en/get-started/writing-on-github/working-with-advanced-formatting/writing-mathematical-expressions), [GitHub 알림 설명](https://docs.github.com/en/get-started/writing-on-github/getting-started-with-writing-and-formatting-on-github/basic-writing-and-formatting-syntax#alerts)

## PC 뷰어 사용성에서 빠진 기능

아래는 앱 전체 소스와 UI 구성을 확인한 결과다. Markdown 문법 준수와는 별개의 제품 기능이다.

| 우선도 | 기능 | 현재 상태와 권장 범위 |
| --- | --- | --- |
| 높음 | 문서 내 찾기 | 검색 입력, 일치 위치 강조, 다음/이전 결과, Ctrl+F 처리가 없다. `Search` 아이콘은 빈 화면 장식이다. 앱 자체 검색 기능이 필요하다. |
| 중간 | 파일명 검색·폴더 전체 검색 | 탐색기 필터나 검색 인덱스가 없다. 문서가 많은 폴더를 위한 별도 개선 항목이다. |
| 중간 | 파일 변경 감지 | watcher가 없다. 우선 현재 문서 수동 새로고침을 제공하고, 이어 자동 갱신을 고려할 수 있다. |
| 중간 | 키보드 문서 탐색 | 뒤로/앞으로는 마우스 버튼 3·4 처리만 있다. 파일 트리는 클릭용 div이고 목차는 href 없는 a라, 링크·버튼에 필요한 키보드 동작을 갖추지 못했다. [목차 항목](../../frontend/src/App.tsx#L537) |
| 중간 | 코드 복사 | 코드 블록 복사 버튼이 없다. 긴 줄 줄바꿈 옵션도 없다. 줄 번호는 선택 사항이다. |
| 중간 | 글자 크기·줄 간격·테마 | 제공되는 슬라이더는 본문 최대 폭 조절이다. 본문 글자 크기, 줄 간격, 밝은 테마 설정은 없다. [폭 조절](../../frontend/src/App.tsx#L413) |
| 중간 | 파일 직접 열기 | 폴더 선택만 제공한다. 파일 선택 대화상자, 드래그 앤 드롭, 시작 인자로 전달받은 파일 열기 처리가 없다. Windows 파일 연결을 완성하려면 이 진입점도 필요하다. |
| 중간 | 인쇄·PDF/HTML 내보내기 | 앱 메뉴·버튼과 인쇄용 CSS가 없다. 기본적으로 전체 화면 높이와 overflow가 제한되어 있어 인쇄 지원 시 별도의 페이지 레이아웃도 필요하다. |
| 낮음 | 현재 절 표시·목차 접기 | 스크롤에 따른 현재 제목 강조, 목차 항목 접기, 패널 숨기기 기능이 없다. |
| 낮음 | 문서·절 북마크와 읽기 세션 복구 | 현재 북마크는 폴더 단위다. 마지막으로 열었던 문서와 절 위치를 앱 재시작 후 복원하는 기능은 없다. |

검색·인쇄를 브라우저 기본 단축키가 대신 제공한다고 가정할 수 없다. 사용 중인 Wails v2.11.0의 [Windows 초기화 코드](https://github.com/wailsapp/wails/blob/v2.11.0/internal/frontend/desktop/windows/frontend.go#L590)는 브라우저 accelerator를 비활성화한다. 현재 EXE에서 네이티브 Ctrl+F/Ctrl+P를 직접 눌러 본 결과는 아니며, 제품 수준의 검색·인쇄 미구현은 소스와 앱 UI로 확인한 사실이다.

## 호환성의 추가 제한과 확인하지 않은 범위

- Markdown 확장자는 `.md`만 허용한다. `.markdown`, `.mdown`은 탐색기 및 내용 읽기에서 지원하지 않는다. [백엔드 확장자 처리](../../app.go#L151)
- URL 인코딩된 확장자 `note%2Emd`는 경로 해석 시 `note.md`가 되지만, 그 전에 파일 종류를 판단해 링크를 무시한다. 실제 경로 함수로 확인했다. [종류 판별](../../frontend/src/utils/documents.ts#L27)
- `.zip`, `.txt`, 폴더 등 지원 대상 밖 로컬 링크를 누르면 기본 이동을 막고 별도 안내 없이 반환한다. 파일 열기 범위와 실패 안내를 정할 필요가 있다. [링크 클릭](../../frontend/src/components/MarkdownDocumentViewer.tsx#L70)
- 로컬 이미지 형식은 PNG/JPEG/GIF/WebP/SVG/BMP로 한정하고 20MB 제한이 있다. AVIF·ICO 등은 지원 목록에 없다. 이는 명시적인 제품 범위이며 GFM 문법 오류는 아니다. [이미지 목록](../../app.go#L56)
- 파일 인코딩 변환은 없다. `os.ReadFile`의 바이트를 바로 Go 문자열로 반환한다. UTF-16·CP949 파일을 지원하려면 별도 판별·변환이 필요하다. 이번에는 해당 인코딩의 EXE 출력까지 재현하지 않았다. [읽기 함수](../../app.go#L166)
- Markdown은 파일 전체를 읽고 렌더링한다. 대용량 문서·다량 이미지·다량 Mermaid에 대한 성능 측정은 하지 않았으므로, 느리다고 확정하지 않는다. 지연 로딩·가상화 여부는 필요 문서 규모가 정해지면 별도 평가할 항목이다.
- 외부 링크의 기본 브라우저 실행, OS 파일 연결, 배포된 EXE의 실제 동작, 모든 Mermaid 다이어그램 종류, 스크린리더 동작은 이번 검증 범위 밖이다.
- 폰트는 Google Fonts를 참조하지만 시스템 폰트 fallback이 있다. 이것만으로 오프라인 Markdown 읽기가 불가능하다고 판단하지 않았다.

## 권장 수정 순서

1. **앵커·목차·문서 링크를 함께 정비한다.** 본문과 목차가 동일한 제목 파싱 결과와 ID를 사용하고, 탐색 대상에 파일 경로와 fragment를 별도 보존한다. 중복 제목, 한글, 기호, HTML 사용자 지정 앵커를 포함한다.
2. **기존 탐색 동작을 고친다.** 문서 전환 전 스크롤 저장, 렌더 후 복원, 현재 파일 새로고침, 이미지 suffix 분리, 실제 파일 경로의 잘못된 디코딩을 해결한다. 문서 내 검색도 이 단계에서 우선 도입한다.
3. **문서 표시 호환성을 넓힌다.** 지원할 HTML 태그·속성을 정하고, 문단 간격·인라인 이미지·표 스크롤과 Mermaid 오류 처리를 보완한다. 허용한 사용자 지정 ID와 링크 fragment가 필터링 과정에서도 일치해야 한다.
4. **주요 문서에 맞는 확장을 추가한다.** 기술 문서용 수식, README용 알림, 노트용 front matter 순으로 필요성을 판단한다. 위키 링크 등은 작성 도구 호환 범위를 정한 뒤 추가한다.
5. **PC 읽기 경험을 확장한다.** 코드 복사, 키보드 탐색, 글자 크기·테마, 파일 직접 열기, 인쇄·내보내기를 진행한다.

첫 구현 작업의 범위는 **A01~A07: 앵커·목차·스크롤 복원**으로 묶는 것이 적절하다. 서로 연결된 문제여서 ID 생성과 탐색 상태를 한 번 정비하면 여러 실패를 함께 해결할 수 있다. A04의 전체 HTML 지원은 허용 범위를 별도로 정해 나눠 진행해도 된다.

## 수정 후 필요한 검증

- 수동 앵커, 한글 제목, 중복 제목, 공백·기호가 있는 fragment, 다른 파일의 fragment 이동.
- Setext·들여쓴 제목, 서식이 들어간 제목, 코드 블록의 가짜 제목 배제.
- A 문서 중간→B 문서→A 문서 복원, 마우스/키보드 이동, 늦게 로드되는 이미지·Mermaid가 있는 문서.
- `<br>`, 접기 영역, HTML 이미지 크기, HTML 주석 숨김, 코드 블록 속 HTML 원문 보존.
- 상대·절대·file URL·UNC 이미지, 쿼리와 fragment, `%`와 `%20`이 실제 폴더명에 있는 경우.
- 잘못된 Mermaid가 있는 문서에서도 나머지 본문을 읽을 수 있고, 오류 안내가 해당 블록 안에 표시되는지.

기존 18개 프런트엔드 테스트는 문서 종류·경로 해석 중심이다. 이 테스트들의 통과는 위 문법·목차·스크롤 호환성을 보장하지 않는다.
