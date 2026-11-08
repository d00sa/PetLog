package com.example.petlog.feature.walk.ui;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import android.os.SystemClock;

import com.naver.maps.geometry.LatLng;

import java.util.ArrayList;
import java.util.List;

public class WalkRepository {
    // DB 저장 요청의 진행 상태를 구분합니다.
    public enum SaveState {
        IDLE,     // 아직 저장 요청을 하지 않은 상태
        SAVING,   // 저장 결과를 기다리는 상태
        SUCCESS,  // DB 저장이 성공한 상태
        ERROR     // 저장에 실패해 재시도가 필요한 상태
    }

    //싱글톤
    private static final WalkRepository INSTANCE = new WalkRepository();
    // 서비스와 화면이 함께 관찰할 산책 상태
    // ViewModel이 새로 만들어져도 같은 Repository의 상태를 읽음
    private final MutableLiveData<Boolean> _walking = new MutableLiveData<>(false);

    // 경로를 구성하는 좌표 목록
    private final MutableLiveData<List<LatLng>> _route = new MutableLiveData<>(new ArrayList<>());
    // 실제 시작 시각, 날짜·시각 표시와 기록 저장에 사용
    private final MutableLiveData<Long> _startedAtMillis = new MutableLiveData<>(0L);

    // 가장 최근에 완료된 산책 결과
    private final MutableLiveData<WalkRecord> _completedRecord = new MutableLiveData<>();

    // 저장 상태가 바뀌면 ViewModel을 통해 화면에 알림
    private final MutableLiveData<SaveState> _saveState = new MutableLiveData<>(SaveState.IDLE);
    // 경과 시간 계산의 기준값
    private long _startedAtElapsedRealtime;
    // 현재 시간 측정 중인지 구분
    private boolean _timeRecording = false;
    // 산책 종료 시 확정한 경과 시간, 나중에 DB에 저장할 값
    private long _finalElapsedMillis = 0L;

    //외부에서 객체를 만들지 못하도록 설정
    private WalkRepository() {
    }

    public static WalkRepository getInstance() {return INSTANCE;}

    // 화면에서는 상태를 직접 변경하지 않고 관찰만 함
    public LiveData<Boolean> getWalking() {return _walking;}

    // ViewModel이 좌표 목록의 변화를 관찰할 수 있도록 제공
    public LiveData<List<LatLng>> getRoute() {return _route;}

    // 수신한 위도·경도를 경로 목록에 추가
    public void addLocation(double latitude, double longitude) {

        // 기존 목록 복사
        List<LatLng> updatedRoute = new ArrayList<>(_route.getValue());
        // 새 위치를 목록 끝에 추가해 이동 순서를 유지
        updatedRoute.add(new LatLng(latitude, longitude));
        // 변경된 목록을 저장하고 관찰자에게 전달
        _route.setValue(updatedRoute);
    }

    // 이전 경로를 빈 목록으로 교체, 화면에도 변경을 전달하도록 함
    public void clearRoute() {
        _route.setValue(new ArrayList<>());
    }

    // 새 산책의 시간 측정 기준을 기록
    public void startTimeRecording() {
        // 새 산책이므로 이전 결과를 초기화
        _finalElapsedMillis = 0L;

        //경과 시간을 계산할 기준값을 기록하고 측정 시작
        _startedAtElapsedRealtime = SystemClock.elapsedRealtime();
        _timeRecording = true;

        // 실제 시작 시각을 기록하고 옵저버에게 전달
        _startedAtMillis.setValue(System.currentTimeMillis());

        // 서비스가 산책 측정을 시작했음을 화면에 알림
        _walking.setValue(true);
    }

    // 산책 시작 후 얼마나 지났는지 밀리초 단위로 반환
    public long getElapsedMillis() {
        // 측정 중이 아니면 확정된 경과 시간을 반환, 산책 시작 전에는 초기값인 0 리턴
        if (!_timeRecording)
            return _finalElapsedMillis;

        // 현재 기준값에서 시작할 때 보관한 기준값을 뺌
        return SystemClock.elapsedRealtime() - _startedAtElapsedRealtime;
    }

    // 종료 순간의 경과 시간을 확정
    public void stopTimeRecording() {
        // 중복 호출해도 이미 확정한 값은 변경X
        if (!_timeRecording)
            return;

        //산책 측정을 끄기 전에 최종 경과 시간을 계산해 보관
        //종료 순간의 시각과 최종 경과 시간을 확정
        long endedAtMillis = System.currentTimeMillis();
        _finalElapsedMillis = getElapsedMillis();
        _timeRecording = false;

        // 정상 종료나 서비스 오류로 측정이 끝나면 화면 상태도 함께 변경
        _walking.setValue(false);

        // DB 저장과 화면 표시에서 함께 사용할 완료 기록을 만듦
        WalkRecord record = new WalkRecord(
                _startedAtMillis.getValue(),
                endedAtMillis,
                _finalElapsedMillis,
                _route.getValue()
        );

        // 새 기록에는 이전 기록의 성공·실패 상태를 적용X
        _saveState.setValue(SaveState.IDLE);
        // 완료 결과를 보관하고 관찰자에게 전달
        _completedRecord.setValue(record);
    }

    // ViewModel이 완료된 산책 결과를 화면에 전달할 때 사용
    public LiveData<WalkRecord> getCompletedRecord() {return _completedRecord;}

    // 저장하지 않을 임시 완료 기록을 비움
    public void discardCompletedRecord() {_completedRecord.setValue(null);}

    // 외부에서는 상태를 관찰만 할 수 있도록 제공
    public LiveData<SaveState> getSaveState() {return _saveState;}

    // 현재 임시 완료 기록의 저장을 요청
    public void saveCompletedRecord() {
        // 저장 중이라면 중복 요청을 막음
        if (_saveState.getValue() == SaveState.SAVING) return;

        // 저장할 기록이 있는지 확인
        WalkRecord record = _completedRecord.getValue();

        if (record == null) {
            _saveState.setValue(SaveState.ERROR);
            return;
        }

        // 저장 처리 시작을 화면에 알림
        _saveState.setValue(SaveState.SAVING);

        // 임시 코드
        // DB 연결 전에는 실패로 처리하고 임시 기록을 유지
        // DB 연결 시 이 부분을 실제 저장 요청과 성공·실패 처리로 교체
        _saveState.setValue(SaveState.ERROR);
    }
}