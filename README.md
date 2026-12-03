# NetworkTermProject

## Java 통합 테스트

프로젝트 루트에서 PowerShell로 실행합니다. 테스트는 별도 서버를 띄우며 5001~5004번 포트를 사용합니다. 컴파일 결과와 로그는 임시 폴더에 저장됩니다.

```powershell
$build = Join-Path $env:TEMP 'network-termproject-java-tests'
New-Item -ItemType Directory -Force $build | Out-Null
javac -encoding UTF-8 -d $build src/*.java tests/*.java
java -ea -cp $build FullGameEndCheck $build (Get-Location).Path
1..5 | ForEach-Object { java -ea -cp $build NetworkGameFlowCheck $build (Get-Location).Path $_ }
java -ea -cp $build EventAutoConfirmCheck $build (Get-Location).Path
1..5 | ForEach-Object { java -ea -cp $build AutoPlayCheck $build (Get-Location).Path $_ }
java -ea -cp $build AutoPlayCheck $build (Get-Location).Path 1 trophy
java -ea -cp $build ChatDisplayCheck
```

`FullGameEndCheck`는 4인 소켓으로 10라운드를 완료하고 최종 순위를 검사합니다. `NetworkGameFlowCheck`는 미니게임 5종을 각각 4인 연결로 실행하며, Swing 클라이언트의 조작과 결과 화면에서 보드 복귀를 검사합니다. 나머지 세 참가자는 테스트 봇입니다.
`EventAutoConfirmCheck`는 5003번 포트에서 이벤트 카드가 10초 후 자동 확인되는지와 수동 확인이 중복 적용되지 않는지 검사합니다.
`AutoPlayCheck`는 5004번 포트에서 참가자가 게임 조작을 전혀 하지 않아도 턴·갈림길·미니게임이 다음 라운드로 진행되는지 검사합니다. 1번은 10라운드 종료까지, 2~5번은 각 미니게임 결과와 2라운드 시작까지 확인합니다. 테스트 서버만 `-Dgame.responseSeconds=1`로 대기 시간을 줄이며 일반 실행은 10초입니다.
`trophy` 인수는 2라운드에 트로피 칸으로 이동해 구매 선택 제한 시간을 확인합니다.
`ChatDisplayCheck`는 클라이언트 채팅창에 채팅 메시지만 표시되는지 검사합니다.

