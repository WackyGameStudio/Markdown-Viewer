# Android Mermaid 글자 누락 수정

2026-09-07. 모바일에도 PC와 같은 SVG 필터 설정 오류가 남아 있어 Mermaid 도형의 글자가 사라졌다. 모바일 렌더러를 수정하고 Android 17/API 37 에뮬레이터의 실제 WebView에서 수정 전후를 비교했다.

## 원인과 수정

앱이 Mermaid의 SVG를 다시 필터링할 때 `foreignObject` 태그만 허용하고 그 안의 HTML 영역은 허용하지 않았다. 그 결과 도형은 남고 글자를 담은 `div/span/p`가 삭제됐다.

[모바일 Mermaid 렌더러](../../mobile/android/viewer-web/src/Mermaid.tsx#L26)에 `HTML_INTEGRATION_POINTS: { foreignobject: true }`를 적용했다. 사용 중인 Mermaid 11.17.0의 내부 필터와 같은 설정이다. DOMPurify 3.4.15, Mermaid `strict` 모드와 스크립트·이벤트 속성·실행 URL 차단을 유지했다. 웹 번들도 다시 만들어 APK에 포함했다.

## 검증

| 항목 | 수정 전 | 수정 후 |
| --- | --- | --- |
| 실제 Android WebView의 도형 8개 | 글자 0개 | 글자 8개, 모두 유효한 텍스트 표시 영역 보유 |
| 한글 분기 | 예/아니오 삭제 | 예/아니오 보존 |
| HTML 줄바꿈 | 0개 | 1개 보존 |
| 다크 테마 글자 | 삭제 | `#ccc` |
| 밝은 테마 글자 | 삭제 | `#333` |
| 흰색 사용자 지정 도형 | 배경만 `#fff`, 글자 삭제 | 배경 `#fff`, 글자 `#111` |

- 모바일 웹 테스트 **33개 통과**. 새 라벨 보존 테스트 2개는 수정 전에 실패하고 수정 후 통과했다.
- Android 단위 테스트 **53개 통과**, 실패/오류 0. TypeScript·Vite·Android lint·APK 빌드 통과.
- [Mermaid WebView 테스트](../../mobile/android/app/src/androidTest/java/com/example/markdownviewer/MermaidDeviceTest.kt) **1개 통과**. 두 테마, 한글·분기, 줄바꿈, 사용자 지정 색상, 텍스트 표시 영역을 검사한다. 수정 전 APK에서는 예상대로 8개 대신 0개라 실패했다.
- 두 테마의 에뮬레이터 화면을 캡처해 글자가 실제로 보이는 것도 확인했다. [WebView 관측 데이터](2026-09-07-mobile-mermaid-label-results.json).
- 사용자 실기기 설치는 진행하지 않았다.

## APK

`MarkdownViewer-Android-mermaid-fixed.apk`

- 디버그 서명, 89,230,660 bytes, 약 85.10 MiB.
- SHA-256: `566A0D4D1F4C00694742752A55E82BFB4486A24669825F26372DEEB1E6898D5E`

이 APK로 업데이트한 뒤 Mermaid가 있는 문서를 다시 열면 수정된 렌더러를 사용한다.
