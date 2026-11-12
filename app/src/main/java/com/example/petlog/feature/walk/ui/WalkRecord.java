package com.example.petlog.feature.walk.ui;

import com.naver.maps.geometry.LatLng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

// 종료된 산책 한 번의 결과
public class WalkRecord {

    // 실제 시작·종료 시각
    private final long _startedAtMillis;
    private final long _endedAtMillis;

    //시계 변경의 영향을 받지 않도록 별도로 계산한 최종 경과 시간
    private final long _elapsedMillis;

    // 산책 중 수집한 좌표 목록
    private final List<LatLng> _route;

    // 기록을 만들 때 한 번만 생성
    // 저장을 재시도해도 같은 ID를 사용해 중복 행 생성을 막음
    private final String _id = UUID.randomUUID().toString();

    public WalkRecord(
            long startedAtMillis,
            long endedAtMillis,
            long elapsedMillis,
            List<LatLng> route) {

        _startedAtMillis = startedAtMillis;
        _endedAtMillis = endedAtMillis;
        _elapsedMillis = elapsedMillis;

        // 다음 산책에서 원본 목록이 바뀌어도 이 기록은 유지
        // 외부에서 기록의 좌표를 추가·삭제하지 못하도록 함
        _route = List.copyOf(route);
    }

    //getter
    public long getStartedAtMillis() {return _startedAtMillis;}

    public long getEndedAtMillis() {return _endedAtMillis;}

    public long getElapsedMillis() {return _elapsedMillis;}

    public List<LatLng> getRoute() {return _route;}

    public String getId() {return _id;}
}