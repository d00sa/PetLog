package com.example.petlog.feature.walk.ui;

import com.naver.maps.geometry.LatLng;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 종료된 산책 한 번의 결과
public class WalkRecord {

    // 실제 시작·종료 시각
    private final long _startedAtMillis;
    private final long _endedAtMillis;

    //시계 변경의 영향을 받지 않도록 별도로 계산한 최종 경과 시간
    private final long _elapsedMillis;

    // 산책 종료 시 확정한 누적 이동 거리, 단위는 미터(m)
    private final double _distanceMeters;

    // 산책 중 수집한 좌표 목록
    private final List<LatLng> _route;
    private final List<String> _petIds;
    private final Map<String, WalkPetEstimate> _petEstimates;

    // 기록을 만들 때 한 번만 생성
    // 저장을 재시도해도 같은 ID를 사용해 중복 행 생성을 막음
    private final String _id = UUID.randomUUID().toString();

    public WalkRecord(
            long startedAtMillis,
            long endedAtMillis,
            long elapsedMillis,
            double distanceMeters,
            List<LatLng> route,
            List<String> petIds,
            Map<String, WalkPetEstimate> petEstimates) {

        _startedAtMillis = startedAtMillis;
        _endedAtMillis = endedAtMillis;
        _elapsedMillis = elapsedMillis;
        _distanceMeters = distanceMeters;

        // 다음 산책에서 원본 목록이 바뀌어도 이 기록은 유지
        // 외부에서 기록의 좌표를 추가·삭제하지 못하도록 함
        _route = List.copyOf(route);
        // 다음 산책의 선택이 바뀌어도 이 기록의 참여 반려견은 유지한다.
        _petIds = Collections.unmodifiableList(new ArrayList<>(petIds));
        _petEstimates = Map.copyOf(petEstimates);
    }

    //getter
    public long getStartedAtMillis() {return _startedAtMillis;}

    public long getEndedAtMillis() {return _endedAtMillis;}

    public long getElapsedMillis() {return _elapsedMillis;}

    // 이 산책 기록에 확정된 최종 이동 거리를 미터 단위로 반환
    public double getDistanceMeters() {return _distanceMeters;}

    public List<LatLng> getRoute() {return _route;}

    public List<String> getPetIds() {return _petIds;}
    public Map<String, WalkPetEstimate> getPetEstimates() {return _petEstimates;}

    public String getId() {return _id;}
}
