# 개발 안내

| 모듈 | 내용 |
|---|---|
| `core` | 하단 바 규칙, 화면 모드, 장면색 계산처럼 플랫폼과 상관없는 Kotlin 코드. iOS에서도 쓸 수 있게 안드로이드 기능을 넣지 않는다 |
| `app` | 안드로이드 앱. 화면은 Jetpack Compose |

JDK 17 이상과 Android SDK가 필요하다.

```sh
./gradlew :app:assembleRelease          # 설치용 APK
./gradlew :core:jvmTest :app:testDebugUnitTest  # 테스트 (안드로이드 7과 16 조건)
./gradlew :app:recordRoborazziDebug     # 모든 화면을 app/build/outputs/roborazzi 에 그림으로 저장
./gradlew :app:connectedDebugAndroidTest  # 연결된 기기나 에뮬레이터에서 테스트
```

## 사진 보정

- 보정값은 `core/edit/Edits.kt` 한 곳에 모은다. 원본은 읽기만 하고, 그릴 때마다 보정값을 다시 적용한다. 자동 보정과 필터도 같은 값을 만든다.
- 그림은 OpenGL ES 3.0 셰이더(`app/src/main/res/raw`)로 그린다. 편집 화면(`PhotoPreview`)과 저장(`PhotoEngine`)이 같은 `PhotoRenderer`를 써서 결과가 같다. 저장할 때는 사진을 나눠 그려 이어 붙인다.
- 밝은 곳과 어두운 곳을 가르는 지도(`LocalMaps`)와 색 표(`ToneTable`)는 `core`에서 계산한다.
- `Adjustment`, `CurveChannel`, `CropRatio`의 `id`는 저장된 편집에 쓰이므로 바꾸지 않는다.
- 셰이더 결과는 에뮬레이터에서 `PhotoEngineTest`로 확인한다. JVM 테스트에는 그래픽 칩이 없어 화면 그림에 보정이 보이지 않는다.

## 자동 보정

`core/auto`가 사진에서 잰 밝기, 색, 노이즈, 기울기와 AI가 본 장면으로 문제를 찾고 보정 세 가지를 만든다. 결과는 전문가 보정과 같은 `Edits`라서 편집 화면에서 이어서 다듬을 수 있다.

AI 모델 두 개는 `app/src/main/assets/scene`에 들어 있고 LiteRT로 폰 안에서만 돌린다. 장면 여덟 가지를 가르는 `subjects.bin`은 `tools/scene-head`로 다시 만든다.

## 자동 빌드

코드를 올릴 때마다 GitHub Actions가 비밀 정보 검사, 테스트, APK 빌드, 안드로이드 7과 16 에뮬레이터 실행을 한다. APK와 화면 그림은 각 실행의 Artifacts에 있다.

## 새 버전 내보내기

`app/build.gradle.kts`의 `versionName`을 올리고 `release-notes/<버전>.md`에 바뀐 점을 적어 main에 올린다. 모든 검사를 통과하면 서명된 APK가 [Releases](https://github.com/lsk0522/gyeol/releases)에 올라간다. 이미 있는 버전은 다시 올리지 않는다.

## 서명 키

이 저장소는 공개이므로 서명 키를 올리지 않는다. Windows에서 `tools/make-signing-key.cmd`를 두 번 눌러 실행하면 키를 만들어 내 문서에 저장하고, GitHub Secrets에 `GYEOL_KEY`로 넣는 과정을 안내한다. 값은 `비밀번호:base64로 바꾼 PKCS12 파일`이다. 키가 없으면 임시 키로 서명하며, 이때는 새 버전을 기존 앱 위에 설치할 수 없어 먼저 지워야 한다.

키를 잃어버리면 같은 앱으로 업데이트할 수 없으므로, 키 폴더를 다른 곳에 하나 더 복사해 둔다.

## 문구 추가

영어는 `app/src/main/res/values/strings.xml`, 한국어는 `values-ko/strings.xml`에 함께 넣는다.
