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
- 색만 바꾸는 도구(색상 혼합, 색 지정, 그레이딩, 흑백, 기본색, 프로파일, LUT, 필터)는 `ColorWork.kt`가 33단계 색 표 하나로 합치고 셰이더는 그 표만 읽는다. 그래서 그래픽 칩 없이 시험할 수 있다.
- 필터와 프로파일은 `Looks.kt`에 보정값으로 적혀 있다.
- 원근은 `Warp.kt`와 `Upright.kt`, 렌즈 색 번짐은 `Aberration.kt`가 계산해 보통 보정값으로 남긴다.
- `Adjustment`, `CurveChannel`, `CropRatio`, `Part`, `Filter`, `Profile`의 `id`는 저장된 편집에 쓰이므로 바꾸지 않는다.
- 편집 기록과 버전은 `HistoryStore`, 프리셋은 `PresetStore`, 불러온 LUT는 `ColorFileStore`가 앱 폴더에 보관한다. 프리셋 백업 파일에는 필요한 LUT도 함께 들어간다.
- 목록에서 편집을 지우면(`EditorTools.forget`) 보정값과 되돌리기 기록만 없앤다. 이름 붙인 버전은 사용자가 일부러 남긴 것이라 그대로 둔다.
- 셰이더에서 `if`나 `?:` 안의 `texture()`는 쓰지 않는다. 갈라지는 경계에서 점이 생기므로 `textureGrad()`를 쓴다. 3차원 텍스처(`sampler3D`)도 쓰지 않는다. 에뮬레이터의 예전 드라이버가 첫 층만 읽는다.
- 셰이더 결과는 에뮬레이터에서 `PhotoEngineTest`로 확인한다. JVM 테스트에는 그래픽 칩이 없어 화면 그림에 보정이 보이지 않는다.

## 마스크, 지우기, 배경 흐림

- 마스크는 `core/edit/Masks.kt`, 지운 곳은 `Repairs.kt`에 있고 `Edits` 안에 들어간다. 위치는 원본 사진의 비율로 적으므로 사진을 잘라도 따라온다. 마스크마다 자기 `Edits`가 있다.
- 마스크가 어디인지는 `MaskMap.kt`가 긴 변 1024 이하의 작은 사진에서 계산하고, 가장자리는 셰이더가 원본 화소를 보고 다시 맞춘다. 손가락이 움직이는 동안에는 더 작은 사진으로 빨리 계산한다.
- 지우기(`RepairWork.kt`)는 셰이더보다 먼저 사진 복사본의 화소를 바꾼다. 순서와 결과를 미리 준비하는 곳은 `app/edit/Preparer.kt` 한 곳이고, 화면과 저장이 함께 쓴다.
- 큰 사진은 한 번에 읽지 않는다. `Pixels.change`와 `piecesOf`가 100만 화소씩 나눠 고치고, 지울 곳은 긴 쪽 1024칸까지만 계산한다(모델은 512칸을 본다). 안드로이드 8 전에는 사진도 앱 메모리에 들어가서, 메모리가 256MB 이하인 폰은 화면용 사진을 2048화소로 연다. 같은 까닭으로 `PhotoEngine`은 지도(사진 분석 25MB, 마스크 하나 13MB)를 하나씩 만들어 그래픽 칩에 넘기고 바로 놓는다.
- 채우는 AI가 없던 물건을 그려 넣을 때가 있다. 둘레에 없는 색이 생긴 곳을 `strangeIn()`이 찾아 그곳만 다시 채운다.
- AI에게 묻는 일은 `app/ai/Findings.kt`의 `Finder` 하나로 모은다. 테스트는 가짜 `Finder`를 쓴다. 한 번 찾은 것은 사진이 열려 있는 동안 기억한다.
- 모델은 `app/src/main/assets/ai`에 있고 만드는 방법은 `tools/models`에 있다. 하나에 최대 250MB쯤 쓰므로 메모리가 3.5GB보다 적은 폰에서는 한 번에 하나만 연다. LiteRT의 빠른 부분(XNNPACK)이 모르는 연산이 하나라도 있으면 모델이 여러 조각으로 나뉘어 메모리와 시간이 몇 배로 늘어난다.
- 화면에서 사진을 만지는 동작은 `ui/PlaceTouch.kt`, 무엇을 고르고 있는지는 `ui/PlacesState.kt`에 있다.

## 자동 보정

`core/auto`가 사진에서 잰 밝기, 색, 노이즈, 기울기와 AI가 본 장면으로 문제를 찾고 보정 세 가지를 만든다. 결과는 전문가 보정과 같은 `Edits`라서 편집 화면에서 이어서 다듬을 수 있다.

AI 모델 두 개는 `app/src/main/assets/scene`에 들어 있고 LiteRT로 폰 안에서만 돌린다. 장면 여덟 가지를 가르는 `subjects.bin`은 `tools/scene-head`로 다시 만든다.

## RAW, AI 복원, 합치기

- RAW는 `app/src/main/cpp`의 네이티브 코드가 현상한다. LibRaw가 센서 값을 읽고, 갤럭시가 쓰는 JPEG XL 압축 DNG는 `dng_unpack.cpp`가 libjxl로 푼다. 결과는 16비트 선형 값(`FinePixels`)이고, 셰이더가 노출과 밝은 영역 복원을 이 값에서 계산한다. 소스는 `CMakeLists.txt`가 빌드할 때 내려받고 해시를 확인한다. `try_raw.cpp`와 `try_merge.cpp`는 PC에서 시험하는 프로그램이다.
- 저장은 `PhotoSaver`가 한다. TIFF와 DNG는 `core`의 `TiffWriter`가 직접 쓴다. HDR은 안드로이드 14부터 게인 맵으로 저장한다.
- AI 노이즈 제거와 선명화는 `Restorer`가 가장 센 값으로 한 번만 계산하고, 슬라이더는 원본과 섞는 양이다. 2배 확대는 저장할 때만 한다.
- 렌즈 정보 `assets/lenses.txt`는 `tools/lenses/make.py`가 Lensfun 자료에서 만든다.
- HDR과 파노라마 합치기는 `merge.cpp`가 하고, 결과는 DNG로 저장해 다시 연다.
- 여백 채우기, 감은 눈, 움직임 영상은 보정값으로 남길 수 없어서 `PhotoRemaker`가 새 파일로 만든다. 계산은 `core/edit`의 `Margins`, `EyeSwap`, `Motion`에 있다.

## 영상 보정

- 계산은 `core/video`에 있습니다. `VideoEdits`가 영상 한 편의 모든 편집을 담습니다: 원본 파일(`Source`), 조각(`Clip`), 조각마다 사진과 같은 `Edits`, 키프레임, 속도, 소리. 앱은 이 값을 바꾸기만 하고 원본 파일은 읽기만 합니다.
- 화면과 저장은 같은 길을 지납니다. `FrameDrawer`가 프레임 하나를 받아 사진과 같은 `PhotoRenderer`로 그립니다. 재생할 때는 `VideoPreview`가, 저장할 때는 `FrameEffect`가 이것을 부릅니다. 소리도 재생과 저장이 같은 `SoundShaper`를 씁니다.
- 재생, 디코딩, 인코딩, 파일 쓰기는 Media3(ExoPlayer와 Transformer)가 합니다. Media3가 넣는 네트워크 권한은 매니페스트에서 뺍니다.
- 깜빡임을 막는 방법: 장면 안에서는 값이 하나이거나 천천히만 바뀝니다. 안개 색처럼 프레임마다 재는 값은 앞 프레임과 섞고, 그레인은 시간에서 계산해 두 번 저장해도 같습니다.
- 자동 보정: `SceneFinder`가 장면이 바뀌는 곳을 찾고, 장면마다 가운데 프레임을 사진처럼 읽습니다. 밝기가 많이 달라지는 장면에는 키프레임을 넣습니다.
- 저장은 `VideoSaver`와 포그라운드 서비스 `VideoSavingService`가 하며, 앱을 떠나도 계속됩니다.
- 기기 테스트는 영상을 직접 만들어 씁니다(`TestVideo`). 번쩍임과 삐 소리가 같은 때에 나는 영상으로 소리 밀림을, 멈춘 장면으로 깜빡임을 잽니다. 안드로이드의 기본 AAC 인코더는 소리를 1600샘플(안드로이드 9까지는 2048샘플) 늦게 내보내는데 그 말을 해 주지 않아서, `EncoderFactory`가 그만큼 당깁니다.
- 드라이버 문제: 에뮬레이터의 안드로이드 7에서는 여러 단계로 만든 `glTexStorage2D` 텍스처에 그릴 수 없습니다. `glTexImage2D`로 만들고 `glGenerateMipmap`을 부릅니다. 디코더의 텍스처는 첫 번째 칸(`GL_TEXTURE0`)에서만 그려지고, 그린 뒤에는 보통 텍스처를 쓰는 프로그램을 한 번 골라야 다음 텍스처가 바르게 묶입니다.
- 안드로이드 7의 `MediaMetadataRetriever`는 정확한 때를 달라고 해도 키프레임만 돌려줍니다. 그래서 안드로이드 8.1까지는 `FrameDecoder`가 직접 디코딩합니다.

## 첫 실행 소개

- `ui/WelcomeScreen.kt`가 여섯 장을 넘기며 앱을 소개하고, 다섯째 장에서 안드로이드에 권한을 묻습니다. 권한은 모두 선택이고 거절해도 앱을 쓸 수 있습니다. 설정의 앱 정보에서 다시 볼 수 있습니다.
- 그림은 `tools/intro/make.py`가 그립니다. 노을 네 장은 같은 자리를 담고 있어서 겹치면 한 사진이 바뀌는 것처럼 보입니다. 크기를 바꾸려면 넷을 함께 바꿔야 합니다.

## 화면 검사

`Screenshots.shoot()`은 화면을 그림으로 남기면서 누를 수 있는 것마다 읽어 줄 이름이 있는지, 손가락으로 누를 만큼 큰지, 글자가 잘리지 않는지도 본다(`Audit.kt`). 새 화면을 만들면 `shoot()`을 한 번 부르면 된다.

## 자동 빌드

코드를 올릴 때마다 GitHub Actions가 비밀 정보 검사, 테스트, APK 빌드, 안드로이드 7과 16 에뮬레이터 실행을 한다. 이어서 서명된 APK를 `.github/scripts/journey.py`가 사람처럼 눌러 쓴다. 0.3.0 위에 덮어 설치하고, 한국어와 영어, 라이트와 다크에서 자동 보정, 편집, 저장, 다시 열기까지 확인한다. APK와 화면 그림은 각 실행의 Artifacts에 있다.

## 새 버전 내보내기

`app/build.gradle.kts`의 `versionName`을 올리고 `release-notes/<버전>.md`에 바뀐 점을 적어 main에 올린다. 모든 검사를 통과하면 서명된 APK가 [Releases](https://github.com/lsk0522/gyeol/releases)에 올라간다. 이미 있는 버전은 다시 올리지 않는다.

## 서명 키

이 저장소는 공개이므로 서명 키를 올리지 않는다. Windows에서 `tools/make-signing-key.cmd`를 두 번 눌러 실행하면 키를 만들어 내 문서에 저장하고, GitHub Secrets에 `GYEOL_KEY`로 넣는 과정을 안내한다. 값은 `비밀번호:base64로 바꾼 PKCS12 파일`이다. 키가 없으면 임시 키로 서명하며, 이때는 새 버전을 기존 앱 위에 설치할 수 없어 먼저 지워야 한다.

키를 잃어버리면 같은 앱으로 업데이트할 수 없으므로, 키 폴더를 다른 곳에 하나 더 복사해 둔다.

## 문구 추가

영어는 `app/src/main/res/values/strings.xml`, 한국어는 `values-ko/strings.xml`에 함께 넣는다.

## 도구 찾기와 설명

`core/edit/Wish.kt`에 사람들이 쓰는 말과 그 말에 맞는 값이 있습니다. 언어 모델이 아니라 정해 둔 말만 알아듣습니다.
패널을 찾는 말은 `ui/FinderScreen.kt`의 `Panel.words`에 있습니다. 새 패널을 만들면 여기에도 말을 더합니다.
메뉴 탭에 나오는 도구는 `ui/MenuTools.kt`의 `PhotoMenu`와 `VideoMenu`에 있습니다. 새 패널을 만들면 여기에 넣고 `Panel.icon`에 그림도 정합니다. 빠뜨리면 `MenuToolsTest`가 실패합니다.
새 보정값을 만들면 `ui/Help.kt`에 설명을 하나 붙입니다. 빠뜨리면 `HelpTest`가 실패합니다. 설명 아래 세 그림은 사용자의 사진에 `core/edit/Examples.kt`의 값을 넣은 것이고, 눈에 띄게 달라지지 않으면 나오지 않습니다. 다른 값이 있어야 움직이는 값은 그 표에 함께 적습니다.

## 새로 찍은 사진과 공유

`auto/NewPhotos.kt`는 사진첩이 바뀌면 안드로이드가 깨워 주는 작업(JobScheduler)으로 새 사진을 보정합니다. 설정을 켠 뒤 `DCIM`의 카메라 폴더에
들어온 JPEG와 HEIC만 다룹니다. 어디까지 했는지는 `core/auto/PhotoLog.kt`가 기억합니다.
다른 앱이 보낸 사진은 `Arrival.kt`가 받습니다. 이 앱의 파일을 가리키는 주소는 받지 않습니다.
