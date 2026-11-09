package com.example.petlog.feature.diary.data;

import com.example.petlog.feature.diary.model.DayRecord;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.Map;

/**
 * 화면 확인용 임시 데이터. 오늘 이전 날짜에 규칙적으로 기록을 만들어 준다.
 * TODO: Supabase 연동 시 이 클래스는 삭제하고 실제 Repository 로 교체.
 */
public class FakeDiaryRepository implements DiaryRepository {

    // 사진 대신 쓰는 임시 이미지(앱 안의 아이콘). 실제 사진이 들어오면 필요 없다.
    private static final String SAMPLE_PHOTO =
            "android.resource://com.example.petlog/drawable/diary_ic_heart";

    @Override
    public void loadMonth(YearMonth month, Callback<Map<LocalDate, DayRecord>> callback) {
        Map<LocalDate, DayRecord> map = new HashMap<>();
        LocalDate today = LocalDate.now();
        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            LocalDate date = month.atDay(d);
            if (date.isAfter(today)) break;
            if ((d * 5 + month.getMonthValue()) % 4 == 0) continue; // 기록 없는 날

            double km = 1.0 + ((d * 7) % 25) / 10.0;
            boolean withPhoto = d % 3 == 0;
            map.put(date, new DayRecord(
                    date,
                    withPhoto ? SAMPLE_PHOTO : null,
                    km,
                    (int) (km * 18),
                    (int) (km * 1480),
                    withPhoto ? d + "일의 임시 일기입니다." : null));
        }
        callback.onSuccess(map);
    }
}
