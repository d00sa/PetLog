# 🐾 PetLog

**반려견의 일상을 기록하고 관리하는 Android 애플리케이션**

PetLog는 반려견의 프로필, 케어 일정, 산책 기록, 사진 일기를 하나의 앱에서 통합 관리할 수 있는 서비스입니다.

반복적인 반려견 관리 활동을 체계적으로 기록하고, 일상 속 소중한 순간을 간편하게 남기는 것을 목표로 합니다.

## 1. 주요 기능

### 🐶 반려견 프로필
- 이메일 기반 회원가입 및 로그인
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

Supabase 및 Google Maps 관련 환경 설정은 해당 기능 연동 시 추가할 예정입니다.

API 키 및 인증 정보는 Git 저장소에 직접 커밋하지 않습니다.

## 7. 개발 현황

**현재 단계: 프로젝트 초기 설정**

- [ ] Android 프로젝트 생성 및 초기 빌드 확인
- [ ] 공통 화면 및 내비게이션 구성
- [ ] Supabase 연동
- [ ] 반려견 프로필 및 사용자 인증
- [ ] 케어 일정 및 알림
- [ ] GPS 산책 기록
- [ ] 캘린더형 사진 일기
- [ ] 자동 빌드 및 테스트 구성
- [ ] Firebase App Distribution 배포

개발 진행 상황에 따라 체크리스트를 갱신합니다.

---

**PetLog — Android Team Project**