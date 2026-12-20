# NetworkTermProject

Java Swing으로 만든 네트워크 보드게임입니다.

## 실행 요구 사항

- JDK 17 이상
- Windows PowerShell

## 실행

프로젝트 폴더에서 다음 명령을 실행합니다. 스크립트가 소스를 먼저 컴파일한 뒤 프로그램을 시작합니다.

```powershell
# 서버와 클라이언트를 함께 실행
.\run.ps1 all

# 각각 따로 실행
.\run.ps1 server
.\run.ps1 client

# 컴파일만 수행
.\run.ps1 build
```

기본 포트는 `5000`입니다. 여러 명이 플레이하려면 서버는 한 번만 실행하고, 각 플레이어가 클라이언트를 실행해 서버 주소와 포트를 입력하면 됩니다.

PowerShell의 실행 정책 때문에 스크립트가 차단되면 현재 실행에만 정책을 우회할 수 있습니다.

```powershell
powershell -ExecutionPolicy Bypass -File .\run.ps1 all
```
