# Android 즈비드 하이브리드 앱 프로젝트

이 AI 바이브코딩으로 생성된 프로젝트는 즈비드 (https://zbd.kr) 안드로이드 앱 프로젝트입니다.

- 99% 이상 바이브코딩으로 생성되었습니다.
- https://play.google.com/store/apps/details?id=kr.zbd.android
  - 스토어 정책상 비공개 테스트 완료 전 까지는 스토어에서 안보일거에요.
- 보기를 원하시는 분들은 althjs@gmail.com 로 메일 주시면, 설치를 위한 url 전달 드리겠습니다.
- 하이브리드앱 개발이 필요하신 분들께 도움이 되길 바랍니다.
- 궁금하신점은 메일 주세요 ^^a


## 📋 버전 정보

버전 정보는 하단의 "## 버전 히스토리" 섹션을 참고하세요.

## 🔧 주요 기능

- **웹뷰 기반 앱**: zbd.kr 웹사이트를 네이티브 앱으로 제공
- **앱 링크 지원**: 웹에서 앱으로 원활한 연결
- **파일 업로드**: 갤러리에서 파일 선택 가능
- **사진 촬영**: 카메라로 직접 사진 촬영 가능
- **권한 관리**: 필요한 권한 자동 요청 및 관리
- **카카오톡 링크 연동**: 웹페이지에서 카카오톡 공유 및 링크 열기 지원



## 프로덕션 서명 키 설정

이 애플리케이션의 릴리스 버전을 빌드하려면 프로덕션 서명 키가 필요합니다. 서명 키를 설정하는 단계는 다음과 같습니다.

### 1. 키스토어 생성

키스토어가 없다면 `keytool` 명령어를 사용하여 생성합니다. 이 명령어를 실행하면 프로젝트 루트의 `keys/` 디렉토리에 `release.keystore` 파일이 생성됩니다.

```bash
keytool -genkeypair -alias my-app-alias -keyalg RSA -keysize 2048 -validity 10000 -keystore keys/release.keystore
```

이 과정에서 키스토어 비밀번호와 키 비밀번호를 입력하라는 메시지가 표시됩니다. 비밀번호는 6자 이상이어야 합니다. 키 비밀번호는 별도로 묻지 않는 경우 일반적으로 키스토어 비밀번호와 동일합니다.

### 2. `gradle.properties` 설정

프로젝트 루트에 있는 `gradle.properties` 파일에 다음 서명 속성을 추가합니다.

```properties
# 릴리스 빌드를 위한 서명 속성
KEYSTORE_PATH=/Users/althjs/nst/android-zbd/keys/release.keystore
KEYSTORE_PASSWORD=YOUR_KEYSTORE_PASSWORD # 실제 키스토어 비밀번호로 교체
KEY_ALIAS=my-app-alias
KEY_PASSWORD=YOUR_KEY_PASSWORD # 실제 키 비밀번호로 교체
android.useAndroidX=true
```

**중요:** `YOUR_KEYSTORE_PASSWORD`와 `YOUR_KEY_PASSWORD`를 키스토어 생성 시 설정한 실제 비밀번호로 교체하세요.

### 3. `app/build.gradle.kts` 설정

`app/build.gradle.kts` 파일은 릴리스 빌드에 이 서명 구성을 사용하도록 업데이트되었습니다. 관련 섹션은 다음과 같습니다.

```kotlin
android {
    // ... 기타 설정 ...

    signingConfigs {
        create("release") {
            storeFile = file(System.getenv("KEYSTORE_PATH") ?: project.findProperty("KEYSTORE_PATH") as String)
            storePassword = file(System.getenv("KEYSTORE_PASSWORD") ?: project.findProperty("KEYSTORE_PASSWORD") as String)
            keyAlias = file(System.getenv("KEY_ALIAS") ?: project.findProperty("KEY_ALIAS") as String)
            keyPassword = file(System.getenv("KEY_PASSWORD") ?: project.findProperty("KEY_PASSWORD") as String)
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    // ... 기타 설정 ...
}
```

### 4. Gradle Wrapper 및 빌드 환경

개발 과정에서 호환성을 보장하고 빌드 문제를 해결하기 위해 Gradle Wrapper 파일(`gradlew`, `gradle/wrapper/gradle-wrapper.properties`, `gradle/wrapper/gradle-wrapper.jar`)이 다시 생성되었습니다.

`JAVA_HOME` 또는 `ClassNotFoundException` 오류가 발생하는 경우 다음을 확인하세요.
*   **Java 17 설치**: Android Gradle Plugin은 Java 17 이상을 필요로 합니다.
*   **`JAVA_HOME` 올바르게 설정**: 예를 들어, 셸 프로필(`.zshrc` 또는 `.bash_profile`)에 `export JAVA_HOME="/opt/homebrew/opt/openjdk@17"`와 같이 설정합니다.
*   **`JAVA_HOME` 접두사와 함께 `./gradlew build` 실행**: `JAVA_HOME="/opt/homebrew/opt/openjdk@17" ./gradlew build`

## 사용 중단된 API 수정

`app/src/main/java/kr/zbd/android/MainActivity.kt` 파일의 `onBackPressed()` 메서드는 뒤로 가기 이벤트를 처리하기 위해 최신 `OnBackPressedCallback`을 사용하도록 업데이트되어 사용 중단 경고를 해결했습니다.

## 프로덕션 빌드 및 설치

### 프로덕션 모드 빌드

릴리즈 버전의 APK를 빌드하려면 다음 명령어를 실행합니다:

```bash
# Java 17 환경에서 릴리즈 빌드
export JAVA_HOME=/opt/homebrew/Cellar/openjdk@17/17.0.15/libexec/openjdk.jdk/Contents/Home
./gradlew assembleRelease
```

빌드가 완료되면 APK 파일이 다음 위치에 생성됩니다:
- `app/build/outputs/apk/release/app-release.apk`

### 휴대폰에 설치

#### 방법 1: ADB를 통한 직접 설치 (USB 연결)

1. **개발자 옵션 활성화**
   - 설정 > 휴대폰 정보 > 빌드 번호를 7회 터치
   - 설정 > 개발자 옵션 > USB 디버깅 활성화

2. **USB 케이블로 휴대폰과 컴퓨터 연결**

3. **연결된 기기 확인**
   ```bash
   adb devices
   ```

4. **APK 설치**
   ```bash
   # 기존 앱이 있다면 제거
   adb uninstall kr.zbd.android
   
   # 새 APK 설치
   adb install app/build/outputs/apk/release/app-release.apk
   ```

#### 방법 2: 파일 전송 후 수동 설치

1. **APK 파일을 휴대폰으로 전송**
   ```bash
   adb push app/build/outputs/apk/release/app-release.apk /sdcard/Download/
   ```

2. **휴대폰에서 설치**
   - 파일 관리자 앱 열기
   - 다운로드 폴더로 이동
   - `app-release.apk` 파일 터치
   - "알 수 없는 소스로부터 앱 설치" 허용 (필요시)
   - 설치 버튼 터치

#### 방법 3: 이메일 또는 클라우드 전송

1. APK 파일을 이메일 첨부 또는 클라우드 스토리지에 업로드
2. 휴대폰에서 파일 다운로드
3. 파일 관리자에서 APK 파일 실행하여 설치

### 설치 후 확인

- 앱 서랍에서 "즐비드" 앱 아이콘 확인
- 앱 실행하여 정상 작동 확인
- 필요시 권한 설정 확인

### 보안 설정

Android 8.0 이상에서는 알 수 없는 소스에서 앱 설치를 허용해야 합니다:
- 설정 > 보안 > 알 수 없는 소스에서 설치 허용
- 또는 설정 > 보안 > 알 수 없는 앱 설치 > 파일 관리자 허용

## App Link 문제 해결

### 문제 상황
- **개발 빌드**: App Link가 정상 작동 (외부 브라우저 → 앱으로 복귀)
- **프로덕션 빌드**: App Link가 작동하지 않음 (웹에서 로그인 완료, 앱으로 복귀 안됨)

### 원인 분석
1. **서명 키 차이**: 개발 빌드와 프로덕션 빌드의 서명 키가 다름
2. **Digital Asset Links 미설정**: zbd.kr 서버에 프로덕션 서명 키 정보가 없음
3. **App Link 자동 검증 실패**: `android:autoVerify="true"` 설정이 실패

### 해결 방법

#### 1. 즉시 해결 (모든 기기에 적용)
AndroidManifest.xml에서 `android:autoVerify="false"` 명시적 설정:
```xml
<intent-filter android:autoVerify="false">
    <action android:name="android.intent.action.VIEW" />
    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />
    <data android:scheme="https"
        android:host="zbd.kr"
        android:pathPrefix="/service/auth/google_callback" />
</intent-filter>
```

**장점**: 모든 기기에서 작동, 추가 설정 불필요  
**단점**: 사용자가 앱 선택 다이얼로그에서 수동으로 앱을 선택해야 함

#### 2. 근본적 해결 (서버 설정 필요)
zbd.kr 서버에 Digital Asset Links 파일 생성:

**파일 경로**: `https://zbd.kr/.well-known/assetlinks.json`

**내용**:
```json
[{
  "relation": ["delegate_permission/common.handle_all_urls"],
  "target": {
    "namespace": "android_app",
    "package_name": "kr.zbd.android",
    "sha256_cert_fingerprints": ["F3:44:36:8A:F7:3D:2E:E6:94:D8:38:23:41:76:78:6E:91:C4:99:BA:A3:65:FC:7B:8C:C3:01:AD:28:DD:A5:4B"]
  }
}]
```

#### 3. 앱 링크 상태 확인
앱 설치 후 App Link 상태 확인:
```bash
adb shell am start -W -a android.intent.action.VIEW -d "https://zbd.kr/service/auth/google_callback" kr.zbd.android
```

#### 4. 로그 확인
앱 실행 중 로그 확인:
```bash
adb logcat -s MainActivity
```

#### 5. 도메인 검증 상태 확인 및 수동 활성화

**도메인 검증 상태 확인:**
```bash
adb shell dumpsys package kr.zbd.android | grep -A 10 -B 5 "Domain verification"
```

**zbd.kr 도메인이 "Disabled" 상태인 경우 수동 활성화:**
```bash
adb shell pm set-app-links-user-selection --package kr.zbd.android --user 0 true zbd.kr
```

**App Link 테스트:**
```bash
adb shell am start -W -a android.intent.action.VIEW -d "https://zbd.kr/service/auth/google_callback" kr.zbd.android
```

### 🚨 중요 사항

#### ADB 명령어 vs 앱 코드 수정

**ADB 명령어 해결 방법**:
- ✅ 현재 기기에서만 작동
- ❌ 다른 기기에 APK 설치 시 동일한 문제 발생
- ❌ 각 기기마다 수동 설정 필요

**앱 코드 수정 방법**:
- ✅ 모든 기기에서 작동
- ✅ APK 배포 시 추가 설정 불필요
- ⚠️ 사용자가 앱 선택 다이얼로그에서 수동 선택 필요

#### 권장사항
1. **테스트 환경**: ADB 명령어로 빠른 테스트
2. **프로덕션 배포**: 앱 코드 수정 (`android:autoVerify="false"`)
3. **최적 환경**: 서버에 Digital Asset Links 파일 설정

### 프로덕션 서명 키 정보
- **SHA256 지문**: `F3:44:36:8A:F7:3D:2E:E6:94:D8:38:23:41:76:78:6E:91:C4:99:BA:A3:65:FC:7B:8C:C3:01:AD:28:DD:A5:4B`
- **패키지명**: `kr.zbd.android`

## 🔗 App Link 설정 가이드

### 📱 android:autoVerify 설정 차이점

#### `android:autoVerify="true"` (권장)
- **동작**: Google이 자동으로 Digital Asset Links 파일을 검증
- **성공 시**: 웹에서 앱으로 **자동 이동** (사용자 선택 불필요)
- **실패 시**: 웹 브라우저에 머물거나 앱 선택 다이얼로그 표시
- **조건**: 서버에 올바른 `assetlinks.json` 파일 필수

#### `android:autoVerify="false"`
- **동작**: 자동 검증 건너뛰기
- **결과**: 항상 **앱 선택 다이얼로그** 표시
- **장점**: 서버 설정과 무관하게 동작
- **단점**: 사용자가 매번 앱을 수동 선택해야 함

### 🌐 Digital Asset Links 파일 생성

#### 1. SHA256 지문 확인
프로덕션 키스토어의 SHA256 지문을 확인합니다:
```bash
keytool -list -v -keystore keys/release.keystore -alias my-app-alias | grep "SHA256:"
```

#### 2. assetlinks.json 파일 생성
서버의 `https://도메인/.well-known/assetlinks.json` 경로에 다음 내용으로 파일을 생성합니다:

```json
[{
  "relation": ["delegate_permission/common.handle_all_urls"],
  "target": {
    "namespace": "android_app",
    "package_name": "kr.zbd.android",
    "sha256_cert_fingerprints": [
      "F3:44:36:8A:F7:3D:2E:E6:94:D8:38:23:41:76:78:6E:91:C4:99:BA:A3:65:FC:7B:8C:C3:01:AD:28:DD:A5:4B"
    ]
  }
}]
```

#### 3. 파일 업로드 확인
```bash
curl -s https://zbd.kr/.well-known/assetlinks.json | jq .
```

#### 4. nginx 캐시 비활성화 (권장)
```nginx
location /.well-known/ {
    expires -1;  # 캐시 비활성화
    alias /srv/octopus-fe-service/.well-known/;
}
```

### 🔍 Google API 캐시 상태 확인

#### 1. Google Digital Asset Links API로 검증
```bash
curl -s "https://digitalassetlinks.googleapis.com/v1/statements:list?source.web.site=https://zbd.kr&relation=delegate_permission/common.handle_all_urls" | jq .
```

#### 2. 올바른 응답 예시
```json
{
  "statements": [{
    "source": {
      "web": { "site": "https://zbd.kr." }
    },
    "relation": "delegate_permission/common.handle_all_urls",
    "target": {
      "androidApp": {
        "packageName": "kr.zbd.android",
        "certificate": {
          "sha256Fingerprint": "F3:44:36:8A:F7:3D:2E:E6:94:D8:38:23:41:76:78:6E:91:C4:99:BA:A3:65:FC:7B:8C:C3:01:AD:28:DD:A5:4B"
        }
      }
    }
  }],
  "maxAge": "3600s"
}
```

#### 3. 캐시 갱신 대기 시간
- **일반적**: 1-4시간
- **최대**: 24시간
- **확인 방법**: `maxAge` 값이 갱신되고 올바른 지문이 표시될 때까지 주기적 확인

#### 4. 앱에서 도메인 검증 상태 확인
```bash
adb shell dumpsys package kr.zbd.android | grep -A 15 "Domain verification"
```

정상 상태:
```
Domain verification state:
  zbd.kr: 1  # 성공 (1024는 실패)
Selection state:
  Enabled:
    zbd.kr
```

#### 5. 강제 재검증
Google 캐시가 갱신된 후:
```bash
adb shell pm verify-app-links --re-verify kr.zbd.android
```


## 버전 히스토리

### v1.0.17 (2025-08-30)
- v.1.0.16에서 패치한 문제 재발생했는데, 다시 수정함

### v1.0.16 (2025-08-30)
- **Android 15 Edge-to-Edge 디스플레이 최적화**
  - Android 15(SDK 35) 타겟팅 앱의 edge-to-edge 디스플레이 지원 개선
  - `androidx.activity:activity-ktx:1.9.1` 라이브러리 추가로 `enableEdgeToEdge()` 함수 지원
  - **주요 개선사항**:
    - Android 15 이상에서 `enableEdgeToEdge()` 호출, 미만 버전에서는 기존 방식 유지
    - WindowInsets 처리 강화: 디스플레이 컷아웃, 필수 시스템 제스처 영역 모두 고려
    - 웹뷰에 상세한 인셋 정보 전달로 JavaScript에서 안전 영역 활용 가능
    - 이미지 뷰어에서도 WindowInsets 적용으로 전체화면에서 안전 영역 보장
  - **Android 15 전용 테마 추가** (`values-v35/themes.xml`):
    - `windowOptOutEdgeToEdgeEnforcement=false`: Edge-to-edge 강제 적용
    - `enforceStatusBarContrast=false`: 상태바 대비 자동 조정 비활성화
    - `enforceNavigationBarContrast=false`: 네비게이션바 대비 자동 조정 비활성화
  - **호환성 향상**: 폴드형 기기, 다양한 화면 비율, Predictive Back Gesture 지원
  - **매니페스트 업데이트**: `android:enableOnBackInvokedCallback="true"` 추가

- **Android 15 지원 중단 API 문제 해결 (2025-08-30)**
  - **Material 라이브러리 업데이트**: `1.10.0` → `1.12.0`
    - `com.google.android.material.datepicker` 관련 지원 중단 API 문제 해결
    - 최신 Material Design 3 컴포넌트 지원 강화
  - **지원 중단 API 완전 제거**:
    - `android.view.Window.setStatusBarColor()` deprecated API 사용 중단
    - `android.view.Window.setNavigationBarColor()` deprecated API 사용 중단
    - 테마 기반 설정으로 완전 전환하여 Android 15 호환성 확보
  - **API 레벨별 테마 최적화**:
    - `values/themes.xml`: 기본 테마 (API 24+)
    - `values-v27/themes.xml`: `windowLightNavigationBar` 지원 (API 27+)
    - `values-night-v27/themes.xml`: 다크 모드 네비게이션 바 최적화
    - `values-v31/themes.xml`: Android 12+ 스플래시 스크린 호환성
    - `values-v35/themes.xml`: Android 15+ Edge-to-Edge 완전 최적화
  - **Android 15 전용 추가 설정**:
    - `android:windowDrawsSystemBarBackgrounds="true"`: 시스템 바 배경 직접 제어
    - `android:windowTranslucentNavigation="true"`: 네비게이션 바 투명도 강화
    - `android:fitsSystemWindows="false"`: Edge-to-Edge 레이아웃 완전 적용
  - **빌드 최적화**: Lint 에러 해결 및 API 레벨별 호환성 검증 완료

### v1.0.15 (2025-08-30)
- **네이버 OAuth 연동 추가**
  - OAuth 연동시 앱/웹 구분방식 요청헤더 UA 값에서 파라미터 형태로 분기
  - 가상키보드 올라올때 웹뷰 리사이징 추가

### v1.0.14 (2025-08-16)
- **상태바(Status Bar) 색상 및 레이아웃 개선**
  - 최신 Android 단말(API 30 이상)에서 상태바 색상이 흰색으로 표시되고 웹뷰와 겹치는 문제 해결.
  - 상태바 배경색을 메인 테마색(`@color/splash_background`)으로 일관되게 적용.
  - 웹뷰 콘텐츠가 상태바와 겹치지 않고 올바르게 배치되도록 레이아웃 조정.
  - **구현 방식**:
    1.  **`themes.xml`**: 상태바를 투명하게 설정하고(`@android:color/transparent`), `android:windowTranslucentStatus`를 `true`로 설정하여 시스템이 상태바 영역을 투명하게 처리하도록 지시.
    2.  **`activity_main.xml`**: 상태바 높이만큼의 `View`를 추가하여 상태바 배경 역할을 하도록 하고, 웹뷰가 이 `View` 아래에 위치하도록 제약 조건 설정.
    3.  **`MainActivity.kt`**:
        *   `WindowCompat.setDecorFitsSystemWindows(window, false)`를 호출하여 앱이 전체 화면을 사용하도록 설정.
        *   `ViewCompat.setOnApplyWindowInsetsListener`를 사용하여 상태바의 실제 높이를 가져와 `activity_main.xml`에 추가한 `View`의 높이로 동적으로 설정.
        *   상태바 아이콘 색상(`isAppearanceLightStatusBars`)을 `false`로 설정하여 어두운 배경에 밝은 아이콘이 표시되도록 함.
  - **관련 파일**:
    - `app/src/main/res/values/themes.xml`
    - `app/src/main/res/values-night/themes.xml`
    - `app/src/main/res/layout/activity_main.xml`
    - `app/src/main/java/kr/zbd/android/MainActivity.kt`

### v1.0.13 (2025-08-15)
- **웹페이지 스크린샷 다운로드 기능 추가**
  - 웹페이지의 특정 영역을 `html2canvas`를 사용하여 캡처하고, 그 결과물을 이미지 파일로 기기에 저장하는 기능을 구현했습니다.
  - **구현 방식**:
    1.  **Javascript Interface**: `MainActivity.kt`에 `WebAppInterface`를 추가하여 `saveImageFromBase64` 메소드를 구현했습니다. 이 메소드는 웹으로부터 Base64로 인코딩된 이미지 데이터를 수신합니다.
    2.  **데이터 전달**: 웹의 자바스크립트는 캡처된 캔버스(canvas)를 Base64 문자열로 변환한 뒤, `window.Android.saveImageFromBase64(...)`를 호출하여 안드로이드 네이티브 코드로 데이터를 전달합니다.
    3.  **파일 저장**: 안드로이드 코드는 전달받은 Base64 데이터를 디코딩하여 비트맵 이미지로 변환하고, `MediaStore` API를 통해 사용자의 **다운로드(Downloads) 폴더**에 저장합니다.
  - **관련 파일**:
    - `app/src/main/java/kr/zbd/android/MainActivity.kt`: 네이티브 저장 로직 구현

- **버그 수정 및 안정성 개선**
  - **다운로드 시 앱 충돌 문제 해결**:
    - **ANR (Application Not Responding) 해결**: 이미지 저장과 같은 무거운 작업을 UI 스레드에서 처리하여 발생하던 앱 멈춤(ANR) 현상을, 해당 작업을 백그라운드 스레드에서 처리하도록 수정하여 해결했습니다.
    - **`blob:` URL 처리 오류 해결**: 기존 `DownloadListener`가 `blob:` URL을 처리하려다 발생하는 충돌을, 해당 URL을 무시하도록 수정하여 근본적인 원인을 제거했습니다.
  - **저장 위치 변경**: 스크린샷 이미지의 저장 위치를 갤러리(Pictures)에서 사용자의 요청에 따라 다운로드(Downloads) 폴더로 변경했습니다.

### v1.0.0 (2025-07-04)
- 첫 번째 공식 릴리즈
- 기본 웹뷰 기능 및 앱 링크 지원
- 파일 업로드 및 사진 촬영 기능 추가
- Google OAuth 연동 지원



### 빌드하고 단말에 설치
```
adb uninstall kr.zbd.android && ./gradlew bundleRelease && rm -f app-release.apks && bundletool build-apks --bundle=app/build/outputs/bundle/release/app-release.aab --output=app-release.apks --ks=keys/release.keystore --ks-pass=pass:1duftlagl! --ks-key-alias=release --key-pass=pass:1duftlagl! && bundletool install-apks --apks=app-release.apks
```
## v1.1.0 — 즈비드 메신저 통합 (2026-12-08)
같은 앱(`kr.zbd.android`) 안에 **업체 관리자 메신저**를 합쳤다. 런처 아이콘이 둘: 「즈비드」(zbd.kr 사이트, 기존) · 「즈비드 메신저」(`ConnectActivity` → `MessengerActivity`).
- 업체 주입: 딥링크 `zbdchat://connect?host=업체주소` · `https://zbd.kr/app/c?host=…` · 스토어 설치 레퍼러 `&referrer=host%3D…` · 직접 입력. 주소는 `chat.{도메인}` 으로 정규화(`Site.kt`)하고 서버 설치 정보로 확인.
- 앱 푸시(FCM): `Push.kt`·`PushService.kt` — 서버가 웹 푸시와 같은 알림 JSON(data `p`)과 등록 주소(`o`)를 보낸다. `o` 가 연결한 업체 메신저 주소면 메신저로, 아니면 zbd.kr 로 연다. 통화(전체 화면 벨)·읽음 취소·같은 화면 보는 중 생략·배지.
- 음성 입력: WebView 에 `SpeechRecognition` 이 없어 `AppBridge.SPEECH_SHIM` 이 `webkitSpeechRecognition` 을 앱 음성 인식에 연결. 음성·영상 통화는 웹 코드 그대로(마이크·카메라 권한만 앱이).
- 웹 화면 쪽 브리지 `window.ZbdApp`(메신저 `AppBridge`, 사이트 `UserAppBridge`) — 푸시 토큰은 해당 주소의 화면에서만 나온다.
- Firebase: `firebase.properties.example` → `firebase.properties`(프로젝트 ID·앱 ID·API 키·발신자 ID, google-services.json 은 안 씀). 서버 `.env FCM_SERVICE_ACCOUNT_FILE`.
- 아직: Firebase 프로젝트 등록, 다른 업체 서버의 FCM 발송 중계(zbd.kr 중계 API), 실기기 시험, Play 등록.
