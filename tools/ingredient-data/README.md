# 재료 검색 목록 만들기

재료 담기 화면의 검색 목록(`frontend/src/items/ingredients.json`)을 공공데이터로 만든다. 결정과 이유는 [ADR 0018](../../docs/adr/0018-재료-검색-목록은-공공데이터를-정리해-정적-파일로.md).

- 출처: 공공데이터포털 [전국통합식품영양성분정보(원재료성식품)표준데이터](https://www.data.go.kr/) Open API (`tn_pubr_public_nutri_material_info_api`). 원 자료는 농촌진흥청 국가표준식품성분표, 국립수산과학원 표준수산물성분표 등이다
- 인증키: 공공데이터포털에서 활용 신청 후 받은 일반 인증키를 `.env`의 `DATA_GO_KR_SERVICE_KEY`에 넣는다. Encoding·Decoding 키 어느 쪽이든 된다. 키는 커밋하지 않는다

```bash
set -a && source .env && set +a && python3 -I tools/ingredient-data/fetch.py   # raw.json (커밋하지 않음)
python3 -I tools/ingredient-data/build.py                                       # ingredients.json (커밋)
```

## 정리 규칙 (`build.py`)
- 이름은 대표식품명. 수산물·해조류는 끝의 '류'를 뗀다 (고등어류 → 고등어)
- `A(B)`는 A를 이름, B를 별칭으로 둔다. 흔히 부르는 쪽이 B인 것은 바꾼다 (큰느타리버섯(새송이버섯) → 새송이버섯)
- 품종명이 대표명으로 끝나면 따로 넣는다 (청양고추). 채소의 잎(깻잎, 호박잎)과 돼지·소·닭·오리고기 부위(돼지 삼겹살)도 넣는다
- 모유·곤충·부산물·국물·밥·즙처럼 냉장고에 담을 일이 적은 것은 뺀다
- 분류·단위·보관 위치는 대분류로 정하고, 다른 것은 `OVERRIDES`에 적는다 (김·미역은 실온, 감자는 실온)
- 원본 행 수(`w`)를 함께 넣는다. 품종·부위가 많이 조사된 재료일수록 흔해서 검색 순서에 쓴다 (표고버섯 19, 밤버섯 1)
- 정리 결과가 500개 미만이면 원본 형식이 바뀐 것으로 보고 덮어쓰지 않는다

## 갱신
`.github/workflows/ingredient-data.yml`이 매년 2월 1일(원본 기준일 12~1월 뒤)에 받기·정리를 돌리고, 바뀐 것이 있으면 PR을 연다. 저장소 Secret `DATA_GO_KR_SERVICE_KEY`가 필요하다. 수동 실행은 Actions 탭의 "Run workflow".

백엔드도 이 파일과 `frontend/src/items/commonItems.json`(흔한 재료)을 빌드할 때 가져가 영수증 품목의 분류를 맞춘다(ADR 0024). 갱신 PR이 열리면 backend-ci도 같이 돈다.
