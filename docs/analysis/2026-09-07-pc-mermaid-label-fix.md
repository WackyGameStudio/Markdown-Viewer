# PC Mermaid 글자 누락 수정

2026-09-07. Mermaid 도형은 나오지만 내부 글자가 사라지는 문제를 재현하고 수정했다.

## 원인

Mermaid는 노드 글자 일부를 SVG의 `foreignObject` 안에 HTML로 만든다. 앱이 Mermaid 결과를 DOMPurify로 다시 필터링할 때 태그 자체만 추가로 허용하고 SVG에서 HTML로 전환되는 지점을 허용하지 않아 내부 `div/span/p`가 제거됐다. 도형과 테마 CSS는 남아 빈 상자로 표시됐다.

실제 설치 버전 Mermaid 11.17.2는 자체 필터링에 `HTML_INTEGRATION_POINTS: { foreignobject: true }`를 사용하고 있었다. 앱의 후속 필터에도 같은 설정을 적용했다. [DOMPurify 설정 정의](https://github.com/cure53/DOMPurify/blob/main/src/config.ts)에 정의된 옵션이며, 스크립트·이벤트 속성·실행 URL 필터와 Mermaid `strict` 모드는 유지했다.

수정 위치: [Mermaid.tsx](../../frontend/src/components/Mermaid.tsx#L25). 도형의 색을 강제로 덮지 않으므로 문서가 지정한 흰색 배경에도 원래 글자색을 표시한다.

## 재현과 검증

- 실제 PC 컴포넌트로 같은 도식을 비교했을 때 수정 전 노드 라벨 **0개**, Mermaid 자체 결과 **7개**, 수정 후 **7개**였다.
- 다크 테마의 글자 `#ccc` / 도형 `#1f2020`, 밝은 테마의 글자 `#333` / 도형 `#ececff`를 확인했다.
- 사용자 지정 흰색 도형 `#fff`와 글자 `#111`이 모두 유지됐다.
- 한글 노드, 예/아니오 분기, 줄바꿈, HTML 엔티티, 시퀀스·상태 도식을 브라우저에서 확인했다.
- [회귀 테스트](../../frontend/src/components/Mermaid.test.tsx#L21)에 밝은/어두운 테마의 HTML 노드·분기 라벨, 줄바꿈·서식·CSS 보존과 위험 요소 제거 검증을 추가했다. 기존 테스트는 SVG 생성과 바인딩을 확인했지만 이 HTML 자식의 보존을 검사하지 않았다.
- 프런트엔드 **44개 테스트**, `go test ./...`, TypeScript·Vite·Wails Windows production 빌드가 통과했다. Windows 네이티브 화면을 새 실행 파일로 띄운 검증은 하지 않았다.

## 실행 파일

`MarkdownViewer-mermaid-fixed.exe`

- 20,572,160 bytes, Windows amd64.
- SHA-256: `6ED6E7D9C634159870261BE9649C1D8D2C32252C265911D185DD4547DB54E283`
- 빌드 명령: `wails build -skipbindings -o MarkdownViewer-mermaid-fixed.exe`

기존 앱을 닫고 이 실행 파일로 다시 열면 수정된 렌더러를 사용한다.
