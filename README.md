<div align="center">

# TripNow

### 실시간 인기 여행지 공유 플랫폼

여행 경험을 공유하고, 사용자 행동 로그로 **지금 뜨는 여행지**를 집계합니다.

<br/>

<img src="https://img.shields.io/badge/Java%2021-007396?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 21">
<img src="https://img.shields.io/badge/Spring%20Boot%203.4-6DB33F?style=for-the-badge&logo=springboot&logoColor=white" alt="Spring Boot 3.4">
<img src="https://img.shields.io/badge/Apache%20Kafka-231F20?style=for-the-badge&logo=apachekafka&logoColor=white" alt="Kafka">
<img src="https://img.shields.io/badge/Elasticsearch-005571?style=for-the-badge&logo=elasticsearch&logoColor=white" alt="Elasticsearch">
<img src="https://img.shields.io/badge/AWS%20ECS-FF9900?style=for-the-badge&logo=amazonwebservices&logoColor=white" alt="AWS ECS">

<br/>

**MSA** · **CQRS** · **Event-Driven** · **Log Pipeline**


</div>

<br/>

---

## 📌 개요

> *"여행은 떠나고 싶은데, 어디로 가야 할지는 좀처럼 정해지지 않습니다."*

**TripNow**는 여행지를 고민하는 사람들의 선택을 돕기 위한 서비스입니다.

사용자가 남긴 여행 경험과 실시간 집계를 통해, **많은 사람들의 선택이 모이는 곳**을 실시간으로 보여줍니다.

<br/>

| 구분 | 내용 |
| :---: | :--- |
| **과정** | 서경 SW아카데미 · 25-1학기 프로젝트 |
| **주제** | 로그 데이터 수집을 통한 고객 데이터 활용 및 분석 |
| **기간** | 초기 개발 `2025.04 ~ 2025.06` <br/> 리팩토링 `2026.03 ~ 2026.12` |

> **📚 리팩토링 일지**
>
> 리팩토링 과정에서 고민한 설계 선택과 그 근거를 기록했습니다. 아키텍처 구성과 기술 결정을 주제별로 나눠 정리한 글을 각 파트에 연결했습니다.
>
> <a href="https://impossible-scraper-904.notion.site/316dd40f05d7806dae8be53c02820534?v=316dd40f05d78054a92b000ce82d3127&source=copy_link"><img src="https://img.shields.io/badge/%EC%A0%84%EC%B2%B4_%EA%B8%80_%EB%B3%B4%EA%B8%B0-2F3437?style=flat-square&logo=notion&logoColor=white" alt="TripNow 프로젝트 리팩토링 일지"></a>


---

## ✨ 주요 기능

### 실시간 사용자 행동 로그 파이프라인

웹 서버에 쌓이는 방문 기록을 수집해 **Format → Filter → Dedup → Sink**의 4단계로 정제하고, Elasticsearch와 S3에 나눠 저장합니다. 정제 규칙은 재배포 없이 관리자 화면에서 바꿀 수 있습니다.

<p align="center">
  <img width="1897" height="741" alt="대시보드1-1" src="https://github.com/user-attachments/assets/e72f93b8-7977-41d4-9e0b-2bd7ee31fdff" />
  <br/>
  <sub>Kibana 행동 로그 대시보드</sub>
</p>


### 실시간 인기 여행지 집계

좋아요 · 댓글 · 조회수 · 평균 별점을 가중합한 **인기도 점수**로 게시글 · 카테고리 · 지역별 순위를 **10초 주기**로 집계합니다. 집계 결과는 Redis Pub/Sub을 거쳐 **SSE**로 브라우저에 바로 전달됩니다.

<p align="center">
  <img width="1307" height="797" alt="1-ranking" src="https://github.com/user-attachments/assets/97eb429f-5117-4501-bc98-ce6e7dd45d08" />
  <br/>
  <sub>실시간 인기 여행지 순위 화면</sub>
</p>

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781fc9e0ef63d67257f14"><img src="https://img.shields.io/badge/Search_Service_--_Ranking-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Search Service - Ranking"></a>

### 여행지 공유 커뮤니티

여행 경험을 게시글로 공유하고 별점이 있는 댓글과 좋아요를 남길 수 있습니다. 제목 · 본문 · 여행지 통합 검색과 자동완성, 카테고리 · 지역 필터를 제공하며, 카카오 소셜 로그인을 지원합니다.

<p align="center">
  <img width="1260" height="902" alt="02_post_detail" src="https://github.com/user-attachments/assets/076e72a9-021c-4660-b89a-d09036040353" />
  <br/>
  <sub>게시글 상세 화면</sub>
</p>

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781b7a80ef815cd3b9328"><img src="https://img.shields.io/badge/Post_Service_--_Pre--signed_URL-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Post Service - Pre-signed URL"></a> <a href="https://impossible-scraper-904.notion.site/422dd40f05d781edaa62ca7e8aabb231"><img src="https://img.shields.io/badge/Member_Service_--_JWT-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Member Service - JWT"></a> <a href="https://impossible-scraper-904.notion.site/422dd40f05d781389e33ed2527342fe5"><img src="https://img.shields.io/badge/Member_Service_--_OAuth_2.0_%EC%86%8C%EC%85%9C_%EB%A1%9C%EA%B7%B8%EC%9D%B8-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Member Service - OAuth 2.0 소셜 로그인"></a><a href="https://impossible-scraper-904.notion.site/41bdd40f05d781998eaaca5c434cdd11"><img src="https://img.shields.io/badge/Search_Service_--_Elasticsearch-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Search Service - Elasticsearch"></a> 

<br/>

---

## 🏗️ 시스템 아키텍처

<p align="center">
  <img width="5370" height="2760" alt="시스템 아키텍처" src="https://github.com/user-attachments/assets/8be5967f-c004-4a39-84d7-838015a3c1ad" />
  <br/>
  <sub>전체 시스템 구성</sub>
</p>

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d7810a978ae9ac6a75f738"><img src="https://img.shields.io/badge/Infrastructure_--_AWS_%EC%95%84%ED%82%A4%ED%85%8D%EC%B2%98-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Infrastructure - AWS 아키텍처"></a>

### 📦 모듈 구성

| 모듈 | 역할 |
| :--- | :--- |
| `api-gateway` | 단일 진입점 · JWT 검증 · 라우팅 · 요청 제한 |
| `discovery-service` | Eureka 서비스 레지스트리 |
| `web-api-service` | BFF — 서비스 응답 조합 · 서킷 브레이커 · 실시간 순위 SSE |
| `member-service` | 회원가입 · 인증 |
| `post-service` | 게시글 · 댓글 · 좋아요 **(쓰기 모델)** |
| `search-service` | Elasticsearch 검색 · 조회 · 인기도 집계 **(읽기 모델)** |
| `user-activity-service` | 행동 로그 정제 · 정제 규칙 관리 |
| `common:core / api / db` | 공통 예외 · 응답 규격 · 엔티티 |
| `common:support:logging / monitoring` | 구조화 로깅 · 분산 추적 · 메트릭 공통 설정 |

서비스는 데이터 처리 특성과 역할을 기준으로 분리했습니다.

- **데이터 변경 단위** — 게시글 · 댓글 · 좋아요는 일관된 관리가 필요하므로 `post-service`에 배치했습니다.
- **읽기 · 쓰기 책임** — 쓰기는 `post-service`, 검색과 조회는 `search-service`가 담당하도록 CQRS를 적용했습니다.
- **부하 특성** — 대량의 행동 로그를 수집하고 정제하는 작업은 `user-activity-service`로 분리했습니다.
- **요청 처리 역할** — 인증과 라우팅은 `api-gateway`, 화면에 필요한 서비스 응답 조합은 `web-api-service`가 담당합니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d78166b9e4c6b8ba08676d"><img src="https://img.shields.io/badge/MSA_%EC%84%9C%EB%B9%84%EC%8A%A4_%EA%B5%AC%EC%A1%B0_%EA%B0%9C%ED%8E%B8_--_%EA%B3%B5%ED%86%B5%EB%AA%A8%EB%93%88_%EC%84%A4%EA%B3%84-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA 서비스 구조 개편 - 공통모듈 설계"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d78105ad0df2fd6456f52d"><img src="https://img.shields.io/badge/Api_Gateway_--_%EC%9D%B8%EC%A6%9D%EA%B3%BC_%EB%9D%BC%EC%9A%B0%ED%8C%85-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Api Gateway - 인증과 라우팅"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781119b22f5a12f200bda"><img src="https://img.shields.io/badge/WebApi_Service_--_BFF_%EC%84%A4%EA%B3%84-2F3437?style=flat-square&logo=notion&logoColor=white" alt="WebApi Service - BFF 설계"></a>

<br/>

### 🖥️ 앱 EC2 / 인프라 EC2 분리

애플리케이션과 상태를 보유하는 인프라를 별도 EC2로 분리했습니다.

- **메모리 사용 특성** — Kafka와 Elasticsearch는 메모리를 상시 점유하며, 특히 Elasticsearch는 스왑 사용 시 성능 저하가 큽니다. 반면 Spring 서비스는 JVM 기동 시 메모리 사용량이 일시적으로 증가합니다. 서로 다른 메모리 사용 패턴이 영향을 주지 않도록 실행 환경을 분리했습니다.
- **변경 주기** — 변경이 잦은 Spring 서비스는 ECS와 CI/CD로 배포하고, 상대적으로 변경이 적은 인프라 서비스는 Docker Compose로 관리합니다.
- **장애 영향 범위** — Elasticsearch 인덱스와 Kafka 오프셋 등 상태를 보유하는 인프라를 애플리케이션과 분리해 애플리케이션 배포와 인프라 변경의 영향 범위를 나누고, 상태 데이터에 대한 운영 부담을 줄였습니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781568ea2fd61a2a436dc"><img src="https://img.shields.io/badge/Infrastructure_--_%EC%9D%B8%ED%94%84%EB%9D%BC_EC2-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Infrastructure - 인프라 EC2"></a>

<br/>

### 🐳 ECS


앱 EC2를 ECS 컨테이너 인스턴스로 등록하고, **7개 Spring 서비스를 각각 ECS 서비스로 운영**합니다.

```
GitHub Actions → ECR 이미지 푸시 → 태스크 정의 갱신 → 배포
```

**배포 안정성**

- 컨테이너가 비정상 종료되면 ECS가 태스크를 재기동합니다.
- 배포 중 health check에 실패하면 ECS 배포 서킷 브레이커가 이전 태스크 정의로 롤백합니다.

**자원 관리**

- 서비스별 메모리 소프트 리밋을 설정해 JVM 7개의 메모리 사용량을 관리합니다.

**시크릿 관리**

- DB 비밀번호 등 민감한 환경 변수는 `.env` 파일 대신 AWS SSM Parameter Store에 저장하고, 태스크 정의에서 참조합니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d78152ac8af6491bf34c1d"><img src="https://img.shields.io/badge/Infrastructure_--_ECS-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Infrastructure - ECS"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d78169af83e1fba20ce51d"><img src="https://img.shields.io/badge/Infrastructure_--_CI%2FCD-2F3437?style=flat-square&logo=notion&logoColor=white" alt="Infrastructure - CI/CD"></a>

<br/>

---

## 🏗️ 데이터 흐름 아키텍처

### 📝 게시글 CQRS
<p align="center">
  <img width="2565" height="1326" alt="CQRS" src="https://github.com/user-attachments/assets/e41600f2-bed7-4a77-ac55-c5e932e85e74" />
  <br/>
  <sub>게시글 CQRS 흐름</sub>
</p>


`post-service`는 MySQL에 원본 데이터를 저장하고 변경 이벤트를 Kafka로 발행합니다. `search-service`는 이벤트를 구독해 Elasticsearch 읽기 모델을 갱신합니다.

조회 비중이 높고 통합 검색 · 자동완성 · 인기도 정렬 등 검색 엔진의 기능이 필요한 서비스 특성을 고려해 읽기 모델을 Elasticsearch로 분리했습니다.

- **저장과 이벤트 발행의 원자성** — 데이터 변경과 이벤트를 하나의 트랜잭션에서 Outbox 테이블에 저장합니다. 커밋 이후 Outbox 이벤트를 Kafka로 발행하며, 전송에 실패한 이벤트는 지수 백오프(1초 ~ 60초)를 적용해 재시도합니다.
- **중복 이벤트와 순서 역전 대응** — 읽기 모델에서 이벤트 버전을 비교해 최신 변경만 반영합니다. 삭제 이벤트는 Tombstone으로 기록해 동일 이벤트의 재수신이나 이벤트 순서 역전으로 이전 상태가 되살아나지 않도록 합니다.
- **쓰기 직후 읽기 보장** — 작성자는 쓰기 응답에 포함된 본문과 버전(`contentVersion`)을 활용해 Elasticsearch 반영을 기다리지 않고 자신의 변경 내용을 확인할 수 있습니다(Read Your Writes).
- **원본 데이터 기준의 정합성 유지** — 권한 검증 · 중복 검사 등 정합성이 중요한 판단과 관리자 조회는 MySQL 원본을 기준으로 처리합니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781dd9baacf1c98d7b76d"><img src="https://img.shields.io/badge/MSA_%EC%84%9C%EB%B9%84%EC%8A%A4_%EA%B5%AC%EC%A1%B0_%EA%B0%9C%ED%8E%B8_--_CQRS-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA 서비스 구조 개편 - CQRS"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781c7950efe9561b95c2f"><img src="https://img.shields.io/badge/%EC%9D%B4%EB%B2%A4%ED%8A%B8_%EA%B8%B0%EB%B0%98_%EC%95%84%ED%82%A4%ED%85%8D%EC%B2%98_--_Kafka-2F3437?style=flat-square&logo=notion&logoColor=white" alt="이벤트 기반 아키텍처 - Kafka"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781e2b6c7e9b8f3f9a585"><img src="https://img.shields.io/badge/%EC%9D%B4%EB%B2%A4%ED%8A%B8_%EA%B8%B0%EB%B0%98_%EC%95%84%ED%82%A4%ED%85%8D%EC%B2%98_--_Outbox_Pattern-2F3437?style=flat-square&logo=notion&logoColor=white" alt="이벤트 기반 아키텍처 - Outbox Pattern"></a> <a href="https://impossible-scraper-904.notion.site/41fdd40f05d7806b8aa9ec13a4f205f2"><img src="https://img.shields.io/badge/%EC%9D%B4%EB%B2%A4%ED%8A%B8_%EA%B8%B0%EB%B0%98_%EC%95%84%ED%82%A4%ED%85%8D%EC%B2%98_--_%EC%B5%9C%EC%A2%85_%EC%9D%BC%EA%B4%80%EC%84%B1-2F3437?style=flat-square&logo=notion&logoColor=white" alt="이벤트 기반 아키텍처 - 최종 일관성"></a>

<br/>

### 📈 사용자 행동 로그 파이프라인
<p align="center">
  <img width="6306" height="1416" alt="UserActivity" src="https://github.com/user-attachments/assets/53013cf6-4fdc-49db-9b9f-7db4f8b0b632" />
  <br/>
  <sub>행동 로그 수집 · 정제 · 저장 · 서빙 흐름</sub>
</p>


1. **수집** — 브라우저의 Matomo Tracker가 전송하는 추적 요청을 Nginx가 수신합니다. Fluentd는 Nginx 액세스 로그를 테일링해 Kafka로 발행합니다.
2. **정제** — `user-activity-service`가 Format → Filter → Dedup → Sink 4단계 정제 프로세스로 로그를 처리합니다. 정제 규칙은 MySQL에서 관리합니다.
3. **저장** — Logstash가 정제된 로그를 구독해 S3에 아카이빙하고 Elasticsearch에 색인합니다.
4. **서빙** — Kibana에서 수집된 로그를 조회하고 시각화합니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d78184b2dbc9ea652f3931"><img src="https://img.shields.io/badge/UserActivity_Service_--_%EB%8D%B0%EC%9D%B4%ED%84%B0_%ED%8C%8C%EC%9D%B4%ED%94%84%EB%9D%BC%EC%9D%B8-2F3437?style=flat-square&logo=notion&logoColor=white" alt="UserActivity Service - 데이터 파이프라인"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d78182835cc147b8e8af80"><img src="https://img.shields.io/badge/UserActivity_Service_--_%EC%A0%95%EC%A0%9C_%ED%94%84%EB%A1%9C%EC%84%B8%EC%8A%A4_%EC%84%A4%EA%B3%84-2F3437?style=flat-square&logo=notion&logoColor=white" alt="UserActivity Service - 정제 프로세스 설계"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781fa808dc9be24f4790f"><img src="https://img.shields.io/badge/UserActivity_Service_--_%EC%A0%80%EC%9E%A5%EA%B3%BC_%EC%84%9C%EB%B9%99-2F3437?style=flat-square&logo=notion&logoColor=white" alt="UserActivity Service - 저장과 서빙"></a>

<br/>

### 🔁 회원 탈퇴 Saga

회원 탈퇴 시 `member-service`, `post-service`, `search-service`에 분산된 데이터를 함께 정리해야 합니다. 서비스별 데이터베이스를 하나의 트랜잭션으로 묶을 수 없으므로, 각 서비스가 탈퇴 이벤트를 구독해 자신의 데이터를 정리하는 Choreography 기반 Saga를 적용했습니다.

- **탈퇴 이후 정리의 지속성** — 회원 탈퇴를 되돌리지 않는 기준점으로 두고, 이후 데이터 정리는 보상 트랜잭션 대신 멱등한 재시도와 DLT로 완료하도록 설계했습니다.
- **정리 상태 추적** — `PENDING` / `DONE` 상태를 기록해 데이터 정리가 지연되거나 실패한 탈퇴 건을 추적할 수 있도록 했습니다.
- **동시성 및 통계 정합성** — 데이터 정리와 사용자의 삭제 요청이 겹치더라도 통계가 중복 차감되지 않도록 삭제 대상 행을 잠근 뒤 처리합니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d7817996a7fc6b1d37bffb"><img src="https://img.shields.io/badge/MSA_%EB%B6%84%EC%82%B0_%ED%8A%B8%EB%9E%9C%EC%9E%AD%EC%85%98_--_Saga_%ED%8C%A8%ED%84%B4-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA 분산 트랜잭션 - Saga 패턴"></a>

<br/>

---

## 🛡️ 안정성 및 운영

### 장애 대응 — 서킷 브레이커와 요청 제한

- **서킷 브레이커** — `web-api-service`의 하위 서비스 호출에 Spring Cloud CircuitBreaker와 Resilience4j를 적용했습니다. 하위 서비스에 장애가 발생하면 빠른 실패 또는 기본 응답으로 처리해, 연쇄적인 응답 지연과 스레드 점유로 장애가 전파되지 않도록 합니다.
- **요청 제한** — Gateway에서 Redis 기반 토큰 버킷 알고리즘을 적용해 Route별 요청을 제한합니다.
    - 회원가입 · 로그인: IP당 분당 10회
    - 쓰기 요청: 사용자당 초당 5회
    - 검색 요청: IP당 초당 20회

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d7819f9729ffcb92ca95f8"><img src="https://img.shields.io/badge/MSA_%EC%9E%A5%EC%95%A0_%EB%8C%80%EC%9D%91_--_%EC%84%9C%ED%82%B7_%EB%B8%8C%EB%A0%88%EC%9D%B4%EC%BB%A4%EC%99%80_%EC%9A%94%EC%B2%AD_%EC%A0%9C%ED%95%9C-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA 장애 대응 - 서킷 브레이커와 요청 제한"></a>

<br/>

### 관측 가능성(Observability) — 구조화 로깅과 분산 추적

- **구조화 로깅** — 모든 서비스가 ECS(Elastic Common Schema) 형식의 JSON 로그를 출력하도록 구성했습니다. 관리자 조치는 별도의 `AUDIT` Logger로 감사 로그에 기록합니다.
- **분산 추적** — `traceId`를 Gateway → Feign → Kafka → `@Async` 구간까지 전파해 비동기 환경에서도 요청의 흐름을 추적할 수 있도록 했습니다. `traceId`는 `X-Trace-Id` 응답 헤더로 클라이언트에도 전달합니다.
- **로그 수집** — 애플리케이션 로그는 Fluentd → Logstash → Elasticsearch 파이프라인으로 수집합니다. 업무 이벤트를 처리하는 Kafka 브로커와 로그 수집 부하를 분리하기 위해 별도의 수집 경로를 사용합니다.

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781e2bd34c0013acf3546"><img src="https://img.shields.io/badge/MSA_Observability_--_%EB%A1%9C%EA%B9%85-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA Observability - 로깅"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d7813e87e2d2b8657a6fc1"><img src="https://img.shields.io/badge/MSA_Observability_--_%EB%B6%84%EC%82%B0_%EC%B6%94%EC%A0%81-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA Observability - 분산 추적"></a>

<br/>

---

## 📊 성능 개선

k6로 동일한 부하 조건(열린 모델, 초당 20건)을 재현하고, Prometheus로 서버 지표를 수집해 개선 전후를 비교했습니다.

| 개선 항목 | 측정 지표 | 개선 전 | 개선 후 |
| :--- | :--- | ---: | ---: |
| 게시글 통계 슬롯 분산 | 인기 게시글 쓰기의 행 잠금 대기 합계 | 662초 | 11.5초 |
| Outbox `(status, sent_at)` 인덱스 | 발행 대기 건수 조회 시간 | 2,872ms | 0.35ms |
| Kafka 전송 콜백 스레드 분리 | 이벤트 발행 지연 p99 | 452ms | 52ms |
| 작성자 닉네임 캐시 (Caffeine) | 상세 조회 p50 | 22.3ms | 15.8ms |
| 서킷 브레이커 적용 | `member-service` 무응답 시 상세 조회 p50 | 1,028ms | 15ms |

> **📝 설계 기록**
>
> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781e09acafa4c5f946645"><img src="https://img.shields.io/badge/MSA_%EC%84%B1%EB%8A%A5_%EA%B0%9C%EC%84%A0_--_%EB%B6%80%ED%95%98_%ED%85%8C%EC%8A%A4%ED%8A%B8%EC%99%80_%EB%A9%94%ED%8A%B8%EB%A6%AD-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA 성능 개선 - 부하 테스트와 메트릭"></a> <a href="https://impossible-scraper-904.notion.site/41bdd40f05d781bea176c46cc355e7bf"><img src="https://img.shields.io/badge/MSA_%EC%84%B1%EB%8A%A5_%EA%B0%9C%EC%84%A0_--_%EC%93%B0%EA%B8%B0_%EA%B2%BD%ED%95%A9%EA%B3%BC_%EB%B0%9C%ED%96%89_%EC%A7%80%EC%97%B0%2C_%EC%A1%B0%ED%9A%8C_%EB%B9%84%EC%9A%A9-2F3437?style=flat-square&logo=notion&logoColor=white" alt="MSA 성능 개선 - 쓰기 경합과 발행 지연, 조회 비용"></a>

<br/>

---

## 🛠️ 기술 스택

**Frontend**

<img src="https://img.shields.io/badge/React-61DAFB?style=flat-square&logo=react&logoColor=black" alt="React"> <img src="https://img.shields.io/badge/JavaScript-F7DF1E?style=flat-square&logo=javascript&logoColor=black" alt="JavaScript"> <img src="https://img.shields.io/badge/Vercel-000000?style=flat-square&logo=vercel&logoColor=white" alt="Vercel">

**Backend**

<img src="https://img.shields.io/badge/Java%2021-007396?style=flat-square&logo=openjdk&logoColor=white" alt="Java"> <img src="https://img.shields.io/badge/Spring%20Boot%203.4-6DB33F?style=flat-square&logo=springboot&logoColor=white" alt="Spring Boot"> <img src="https://img.shields.io/badge/Spring%20Cloud-6DB33F?style=flat-square&logo=spring&logoColor=white" alt="Spring Cloud"> <img src="https://img.shields.io/badge/Eureka%20%C2%B7%20Gateway%20%C2%B7%20OpenFeign-6DB33F?style=flat-square" alt="Eureka Gateway OpenFeign"> <img src="https://img.shields.io/badge/Resilience4j-6DB33F?style=flat-square" alt="Resilience4j"> <img src="https://img.shields.io/badge/Caffeine-6DB33F?style=flat-square" alt="Caffeine">

**Data Store**

<img src="https://img.shields.io/badge/MySQL%20(RDS)-4479A1?style=flat-square&logo=mysql&logoColor=white" alt="MySQL"> <img src="https://img.shields.io/badge/Redis-DC382D?style=flat-square&logo=redis&logoColor=white" alt="Redis"> <img src="https://img.shields.io/badge/Elasticsearch%208.15%20(nori)-005571?style=flat-square&logo=elasticsearch&logoColor=white" alt="Elasticsearch"> <img src="https://img.shields.io/badge/Amazon%20S3-569A31?style=flat-square&logo=amazons3&logoColor=white" alt="S3">

**Streaming · Analytics**

<img src="https://img.shields.io/badge/Apache%20Kafka-231F20?style=flat-square&logo=apachekafka&logoColor=white" alt="Kafka"> <img src="https://img.shields.io/badge/Fluentd-0E83C8?style=flat-square&logo=fluentd&logoColor=white" alt="Fluentd"> <img src="https://img.shields.io/badge/Logstash-005571?style=flat-square&logo=logstash&logoColor=white" alt="Logstash"> <img src="https://img.shields.io/badge/Kibana-005571?style=flat-square&logo=kibana&logoColor=white" alt="Kibana"> <img src="https://img.shields.io/badge/Matomo-3152A0?style=flat-square&logo=matomo&logoColor=white" alt="Matomo">

**Infra · CI/CD**

<img src="https://img.shields.io/badge/Docker%20Compose-2496ED?style=flat-square&logo=docker&logoColor=white" alt="Docker Compose"> <img src="https://img.shields.io/badge/AWS%20ECS%20%C2%B7%20ECR%20%C2%B7%20ALB-FF9900?style=flat-square&logo=amazonwebservices&logoColor=white" alt="AWS"> <img src="https://img.shields.io/badge/Route%2053%20%C2%B7%20SSM-FF9900?style=flat-square&logo=amazonwebservices&logoColor=white" alt="Route53 SSM"> <img src="https://img.shields.io/badge/GitHub%20Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white" alt="GitHub Actions">

**Observability · Test**

<img src="https://img.shields.io/badge/Micrometer%20Tracing%20(OpenTelemetry)-000000?style=flat-square&logo=opentelemetry&logoColor=white" alt="OpenTelemetry"> <img src="https://img.shields.io/badge/Prometheus%20%C2%B7%20Grafana-E6522C?style=flat-square&logo=prometheus&logoColor=white" alt="Prometheus Grafana"> <img src="https://img.shields.io/badge/k6-7D64FF?style=flat-square&logo=k6&logoColor=white" alt="k6"> <img src="https://img.shields.io/badge/Testcontainers-2496ED?style=flat-square" alt="Testcontainers">
