# Weltax

유튜브 링크를 붙여넣으면 MP3나 MP4로 저장하는 안드로이드 앱입니다. 서버 없이 폰 안에서 yt-dlp와 ffmpeg로 변환합니다.

## APK 받기

Actions 탭 > 최신 실행 > Artifacts 의 `Weltax-apk` 를 받아 압축을 풀고, 폰 CPU에 맞는 파일(대부분 `arm64-v8a`)을 설치합니다. `v1.0.0` 같은 태그를 푸시하면 Releases 에도 올라갑니다.

## 서명

기본값은 저장소에 들어 있는 공개 키(`app/weltax-public.keystore`)로 서명합니다. 개인 설치용입니다. 비공개 키를 쓰려면 Secrets 에 `WELTAX_KEYSTORE_BASE64`, `WELTAX_KEYSTORE_PASSWORD`, `WELTAX_KEY_ALIAS`, `WELTAX_KEY_PASSWORD` 를 넣으세요.

## 알아둘 점

- 실제 유튜브와 기기에서 아직 실행해 보지 않았습니다.
- 일부 네트워크에서는 유튜브가 봇 확인을 요구해 실패할 수 있습니다. 앱의 yt-dlp 업데이트로 대부분 해결됩니다.
- 저작권이 있는 영상은 권리자의 허락 없이 저장하거나 배포하면 안 됩니다. YouTube 이용약관도 확인하세요.
