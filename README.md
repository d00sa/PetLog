# 🐾 PetLog

**반려견의 일상을 기록하고 관리하는 Android 애플리케이션**

PetLog는 반려견의 프로필, 케어 일정, 산책 기록, 사진 일기를 하나의 앱에서 통합 관리할 수 있는 서비스입니다.

반복적인 반려견 관리 활동을 체계적으로 기록하고, 일상 속 소중한 순간을 간편하게 남기는 것을 목표로 합니다.

## 1. 주요 기능

### 🐶 반려견 프로필
- Google 계정으로 회원가입 및 로그인
- 반려견 프로필 등록, 조회, 수정
- 반려견 사진 및 기본 정보 관리

### 📅 케어 일정 및 알림
- 예방접종, 목욕 등 케어 일정 관리
- 일정 등록, 조회, 수정, 삭제
- 일정 완료 처리 및 관리 이력 확인
- 예정된 일정의 임박 알림

### 🐕 GPS 산책 기록
- 실시간 GPS 기반 산책 경로 표시
- 산책 시간 및 이동 거리 측정
- 산책 기록 저장 및 조회
- 지도에서 주변 동물병원 검색

### 📷 캘린더형 사진 일기
- 월별 캘린더 기반 일기 관리
- 날짜별 사진 및 텍스트 기록
- 캘린더 날짜 칸에 대표 사진 표시
- 일기 조회, 수정 및 삭제

## 2. 기술 스택

| 구분 | 기술 |
|---|---|
| Platform | Android |
| Language | Java |
| UI | XML, Material Components |
| Architecture | MVVM + Repository |
| Database | Supabase PostgreSQL |
| Authentication | Supabase Auth |
| Storage | Supabase Storage |
| Map | Google Maps SDK |
| Location | Android Location API |
| Collaboration | GitHub, GitHub Issues, Pull Requests |
| CI/CD | GitHub Actions, Firebase App Distribution |

※ 기술 스택은 개발 과정에서 일부 변경될 수 있습니다.

## 3. 프로젝트 아키텍처

Feature-Based Package Structure를 기반으로 기능별 코드를 분리합니다.

- **UI:** Activity, Fragment, XML을 통한 화면 구성
- **ViewModel:** 화면 상태 및 UI 관련 로직 관리
- **Repository:** Supabase 데이터 접근 및 관리
- **Model:** 애플리케이션 데이터 객체
- **Core:** 네트워크, 인증 세션 등 공통 기능

단일 Android `app` 모듈을 사용하며, 기능별로 UI, 데이터 접근, 모델을 구성합니다.

**주요 화면 구성**

- `AuthActivity`: 로그인 및 회원가입
- `MainActivity`: 하단 내비게이션 및 Fragment 관리
  - Pet
  - Care
  - Walk
  - Diary

## 4. 개발 일정

4명의 팀원이 4주 동안 Scrum 기반 애자일 방식으로 개발합니다.

| Sprint | 목표 |
|---|---|
| Sprint 1 | 프로젝트 기반 구축 및 기능별 최소 동작 구현 |
| Sprint 2 | 프로필, 케어, GPS, 사진 일기 기능 확장 |
| Sprint 3 | 알림, 산책 기록, 주변 시설 등 핵심 기능 완성 |
| Sprint 4 | 통합 테스트, 오류 수정 및 배포 |

각 Sprint에서는 UI, 비즈니스 로직, 데이터 연동을 함께 구현하는 **Vertical Slice** 방식을 적용합니다.

## 5. Git 협업 방식

GitHub Issues와 Pull Request를 중심으로 작업을 관리합니다.

### 브랜치 전략

- `main`: 안정적인 통합 브랜치
- `feature/*`: 기능 개발
- `fix/*`: 버그 수정
- `chore/*`: 환경 설정 및 유지보수

### 개발 절차

1. GitHub Issue 생성
2. 작업 브랜치 생성
3. 기능 구현 및 테스트
4. Pull Request 생성
5. 코드 리뷰 및 CI 검사
6. `main` 브랜치에 병합

`main` 브랜치에 직접 Push하는 대신 Pull Request를 통한 코드 통합을 원칙으로 합니다.

## 6. 개발 환경 설정

### 요구 환경

- Android Studio
- Android SDK (Minimum API 26)
- JDK (프로젝트 Gradle 설정에 맞는 버전)
- Git

### 프로젝트 실행

1. 저장소 Clone
2. Android Studio에서 프로젝트 열기
3. Gradle Sync 완료
4. 에뮬레이터 또는 실제 Android 기기 연결
5. 앱 빌드 및 실행

팀원은 Google Cloud, Supabase, Firebase 설정 없이 위 단계로 시작할 수 있습니다. 공개 로그인 설정을 넣지 않은 디버그 앱에서 **로컬 미리보기 열기**를 누르면 Pet, Care, Walk, Diary 탭으로 이동합니다. 각 기능에 추가한 테스트 데이터로 화면을 확인할 수 있으며, 배포 앱에는 이 진입 경로가 없습니다.

### Google 로그인 설정 (프로젝트 관리자)

1. Google Cloud에서 OAuth 웹 애플리케이션 클라이언트를 만들고, Android 클라이언트에 앱 패키지 `com.example.petlog`와 설치할 빌드의 서명 SHA-1을 등록합니다. SHA-1은 `gradlew :app:signingReport`에서 확인할 수 있습니다.
2. Supabase Auth의 Google 제공업체를 활성화하고 Google **웹** 클라이언트 ID와 클라이언트 보안 비밀을 등록합니다. Google Cloud 웹 클라이언트의 승인된 리디렉션 URI에는 Supabase 대시보드에 표시된 콜백 URL을 추가합니다. 여러 클라이언트 ID를 등록할 경우 웹 클라이언트 ID를 맨 앞에 둡니다.
3. 관리자가 로컬에서 실제 로그인을 검증할 때는 프로젝트 루트의 `local.properties`에 아래 값을 추가합니다. 배포용 GitHub Actions에서는 같은 이름으로 저장소 **Variables**를 설정합니다. 로컬 빌드에서 환경변수에 값이 있으면 해당 값을 우선 사용합니다.

```properties
GOOGLE_WEB_CLIENT_ID=YOUR_WEB_CLIENT_ID.apps.googleusercontent.com
SUPABASE_URL=https://YOUR_PROJECT.supabase.co
SUPABASE_PUBLISHABLE_KEY=sb_publishable_YOUR_KEY
```

앱은 `sb_publishable_` 키만 받습니다. 세 공개 값이 모두 비어 있으면 디버그 앱에 로컬 미리보기가 표시됩니다. 일부 값만 입력한 경우에는 인증 설정 안내를 표시합니다.

로그인 버튼은 [Google에서 제공하는 Android용 이미지](https://developers.google.com/identity/branding-guidelines)를 사용합니다.

### 기능 Repository 개발

Supabase 테이블과 RLS 정책이 준비되어 있으므로 기능별 Repository는 실제 DB에 연결해 개발합니다.

1. 팀에서 공유한 공개 설정 3개를 각자의 `local.properties`에 넣습니다. 로컬 APK에서 Google 로그인을 테스트할 때는 관리자에게 해당 APK의 Debug SHA-1 등록을 요청합니다.
2. 담당 기능의 테이블명과 컬럼에 맞춰 Java 모델과 Retrofit 인터페이스를 정의합니다. 예를 들어 테이블명이 `walks`이면 `WalkApi`의 조회 경로는 `@GET("rest/v1/walks")`입니다.
3. 로그인 후 `WalkRepository`에서 아래처럼 API를 만들고 비동기로 호출합니다.

```java
WalkApi api = new AuthRepository(context.getApplicationContext())
        .createAuthenticatedService(WalkApi.class);
```

공통 클라이언트가 Publishable Key와 로그인한 사용자의 액세스 토큰을 붙이고, 요청 전에 만료된 세션을 갱신합니다. 조회·추가·수정·삭제 권한은 해당 테이블에 설정된 RLS 정책을 따릅니다. 기능별 Repository는 `AuthRepository.SignInRequiredException`을 로그인 필요 상태로 전달하고 HTTP 오류와 네트워크 실패를 별도로 처리합니다.

### Firebase App Distribution 배포

PR과 수동 실행에서는 서버 설정 없이 디버그 빌드, 단위 테스트, Lint를 실행합니다. `main` 배포는 기존 `PETLOG_DEBUG_KEYSTORE_BASE64`, `FIREBASE_SERVICE_ACCOUNT_JSON`, `FIREBASE_APP_ID`와 `petlog-testers` 그룹을 사용합니다. 기존 고정 Debug 키로 서명한 APK에 공개 로그인 설정을 넣어 Firebase에 올립니다.

Google 로그인을 배포에 연결할 때 관리자가 추가할 설정은 두 가지입니다.

1. GitHub 저장소 **Variables**에 `GOOGLE_WEB_CLIENT_ID`, `SUPABASE_URL`, `SUPABASE_PUBLISHABLE_KEY`를 등록합니다. 값이 빠지면 워크플로가 업로드 전에 실패합니다.
2. 기존 배포용 Debug 키스토어의 SHA-1을 Google Cloud에서 `com.example.petlog`의 Android OAuth 클라이언트로 등록합니다. 이 SHA-1은 기존 Firebase APK의 서명 인증서에서도 확인할 수 있습니다.

팀원은 Firebase App Tester에서 APK를 설치하고 자신의 Google 계정으로 로그인해 실제 연동을 테스트할 수 있습니다. Google Cloud나 Supabase 콘솔 권한은 필요 없습니다.

## 7. 개발 현황

**현재 단계: 프로젝트 초기 설정**

- [x] Android 프로젝트 생성 및 초기 빌드 확인
- [x] 공통 화면 및 내비게이션 구성
- [x] Supabase 연동
- [ ] 반려견 프로필 및 사용자 인증
- [ ] 케어 일정 및 알림
- [ ] GPS 산책 기록
- [ ] 캘린더형 사진 일기
- [ ] 자동 빌드 및 테스트 구성
- [ ] Firebase App Distribution 배포

개발 진행 상황에 따라 체크리스트를 갱신합니다.

---

**PetLog — Android Team Project**
