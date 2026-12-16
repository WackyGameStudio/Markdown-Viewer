# Markdown Viewer

Windows와 Android에서 Markdown과 로컬 문서를 읽는 뷰어입니다. Windows 앱은 Wails로, Android 앱은 Kotlin과 Jetpack Compose로 구성되어 있습니다.

- Windows x64용 [v0.2.0 EXE](https://github.com/WackyGameStudio/Markdown-Viewer/releases/download/v0.2.0/MarkdownViewer-0.2.0-windows-amd64.exe)
- Android 9 이상용 [v0.2.0 APK](https://github.com/WackyGameStudio/Markdown-Viewer/releases/download/v0.2.0/MarkdownViewer-0.2.0-android.apk)
- Android [설치·빌드 안내](./mobile/android/README.md)
- [변경 내역](./CHANGELOG.md)

## Windows

| 종류 | 지원 확장자 | 보기 제한 |
| --- | --- | --- |
| Markdown | `.md`, `.markdown`, `.mdown` | 5 MiB |
| 이미지 | `.png`, `.jpg`, `.jpeg`, `.gif`, `.webp`, `.svg`, `.bmp`, `.avif`, `.ico` | 20 MiB |
| PDF | `.pdf` | 50 MiB |

- 파일이나 폴더 직접 열기, 끌어 놓기, 최근 폴더, 폴더·문서·절 북마크
- GFM, KaTeX 수식, Mermaid, 코드 강조·복사, 각주, 허용 목록을 거친 인라인 HTML
- 목차와 현재 절 표시, 문서·폴더 본문 검색, 방문 기록과 읽던 위치 복원
- 읽기 테마·글자 크기·줄 간격과 UTF-8·UTF-16·CP949 인코딩 설정
- Markdown의 로컬 파일 링크 및 상대 경로·절대 경로·`file://` 이미지 표시
- Markdown을 HTML로 내보내거나 인쇄 대화 상자에서 PDF로 저장
- 이미지의 확대·회전·화면 맞춤과 PDF의 페이지 이동·확대·회전·비밀번호 입력
- PDF.js 렌더링 자산을 번들에 포함해 로컬 PDF를 오프라인으로 열기

| 단축키 | 동작 |
| --- | --- |
| `Ctrl+O` | 파일 열기 |
| `Ctrl+Shift+O` | 폴더 열기 |
| `Ctrl+F` | Markdown 문서 내 찾기 |
| `Ctrl+P` | Markdown 인쇄 또는 PDF 저장 |

### Windows 개발과 테스트

Go 1.23 이상, Node.js 24와 npm, Wails v2 CLI 및 WebView2 런타임이 필요합니다. 저장소 루트의 PowerShell에서 실행합니다.

```powershell
npm ci --prefix frontend
wails dev
```

테스트와 릴리스 빌드는 다음 명령으로 실행합니다. 프런트엔드 빌드를 먼저 실행하면 Go가 임베드할 웹 자산이 생성됩니다.

```powershell
npm test --prefix frontend
npm run build --prefix frontend
go test -count=1 ./...
wails build -skipbindings
```

실행 파일은 `build/bin/MarkdownViewer.exe`에 생성됩니다.

## Android

Markdown, 이미지, PDF, Office, HTML과 영상을 지원합니다. 기기 폴더나 SMB 공유를 탐색하고, SMB 폴더를 기기에 보관해 오프라인에서 열 수 있습니다. 집중 모드, 화면 크기에 맞춰 바뀌는 레이아웃, 제스처 바인딩, 지원되는 펜의 원격 스크롤을 제공합니다.

지원 형식, 기능별 사용법, SDK 설정과 디버그 APK 빌드는 [Android README](./mobile/android/README.md)에 정리되어 있습니다.
