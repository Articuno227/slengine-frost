# Slengine Frost ❄️

[English](README.md) · [Українська](README.uk.md) · [Español](README.es.md) · [Português (Brasil)](README.pt-BR.md) · [Deutsch](README.de.md) · [Français](README.fr.md) · [Polski](README.pl.md) · [Türkçe](README.tr.md) · [日本語](README.ja.md) · 한국어

Brawl Stars 랭크 드래프트를 위한 [Slengine](https://github.com/Slesta21/slengine-ios)의 독립적인 비공식 Android 포크입니다.

## 기능
- 브롤러 3명으로 구성된 초기 팀 계획과 슬롯별 최대 2개의 호환 대안. 본인과 팀원에게 별도의 추천 제공.
- 간결한 2열 Frost 오버레이, Material You, 움직이는 카드 인식, 다시 열 수 있는 권한 설정.
- 최종 준비 화면에 승률과 아군 3명 모두의 목표·회피·지원 조언을 표시합니다. Frost 기본 크기 90%, 터치 통과 투명도 40% 수정, 선택적 1회 최소화.
- 랭크 데이터 무손실 압축, 인식 최적화 및 더 빠른 CI.
- 선택적인 수동 경기 메모 및 집계 성능 측정: 기기 내에서만 저장, 기본 비활성화, 명시적 동의 필요.

## 상태
**[1.9 — 최신 공개 릴리스](https://github.com/Articuno227/slengine-frost/releases/tag/android-latest).** 자동 테스트 1,102개 통과(기존 4개 제외). 1.9의 실제 휴대전화 검증은 아직 진행하지 않았습니다.

**1.9:** 수동 백업·복원, 시작 카운트다운 후 한 번만 최소화(기본 활성화), 확인이 필요한 선택적 기기 내 결과 힌트, 상대를 알 수 없는 이벤트에서 임시 맵 추천. 이벤트 변형 규칙은 반영하지 않습니다.

[1.9 소스 코드](https://github.com/Articuno227/slengine-frost/tree/a092b74f0ae376dc97cd8785827b69983b4b94e1)

## 미리 보기
1.9 버전 CI에서 생성한 합성 데모 화면이며 실제 경기가 아닙니다.
<p align="center">
  <img src="docs/screenshots/live.png" width="220" alt="Live demo">
  <img src="docs/screenshots/overlay.png" width="220" alt="Overlay settings">
  <img src="docs/screenshots/settings.png" width="220" alt="Overlay behavior">
</p>

## 사용 및 개인정보 보호
Android 8 이상. Live에는 화면 캡처 및 오버레이 권한이 필요합니다. 플레이어가 직접 판단합니다. 동일한 성공한 드래프트 GET 요청은 최대 5분 동안 재사용하며 프로필과 인식 캐시는 기기에 보관됩니다. 수동 새로고침만 사용하며 추가 폴링, 스크린샷 업로드, 경기 결과 자동 기록은 없습니다.

## 제작
[Slesta의 Slengine](https://github.com/Slesta21/slengine-ios)의 비공식 포크. Slengine API: [slesdrafts.com](https://slesdrafts.com).
포크 소유자: **Articuno227** · AI 지원 개발: **Dottie 및 Astra (ChatGPT, by OpenAI)**.
[라이선스](LICENSE): Slesta의 서면 허가와 조건에 따라 공개할 수 있습니다. Frost의 오류는 Slengine이 아닌 [이 저장소](https://github.com/Articuno227/slengine-frost/issues)에 신고해 주세요. Supercell의 공식 승인을 받지 않은 팬 프로젝트입니다.

[Development](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DEVELOPMENT.md) · [Ranked data](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/DATA.md) · [Recognition benchmarks](https://github.com/Articuno227/slengine-frost/blob/a092b74f0ae376dc97cd8785827b69983b4b94e1/android-app/benchmarks/recognition/README.md)
