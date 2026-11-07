package com.example.petlog.feature.care.data;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import android.content.Context;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.petlog.feature.care.data.CareScheduleRepository.PetRow;
import com.example.petlog.feature.care.data.CareScheduleRepository.ScheduleRow;
import org.junit.Test;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** 로그인한 개발 기기에서 -e careLiveTest true를 명시한 경우에만 실제 DB를 사용합니다. */
public class CareScheduleDatabaseTest {
    @Test
    public void createsReadsAndRetriesScheduleWithoutDuplicating() throws Exception {
        assumeTrue("true".equals(InstrumentationRegistry.getArguments().getString("careLiveTest")));
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        CareScheduleRepository repository = new CareScheduleRepository(context);
        PetRow pet = repository.ensureTestPet();
        assertNotNull(pet.id);
        assertEquals(CareScheduleRepository.TEST_PET_NAME, pet.name);
        String id = UUID.randomUUID().toString();
        LocalDate date = LocalDate.now().plusDays(2);
        try {
            ScheduleRow saved = repository.addSchedule(id, pet.id, "grooming",
                    "[테스트] 케어 DB 저장 확인", "자동 저장·재조회 검증용", date);
            assertEquals(id, saved.id);
            assertEquals(date, saved.date());

            // 새 Repository로 재조회해 메모리나 로컬 파일과 무관한 저장을 검증합니다.
            CareScheduleRepository reopened = new CareScheduleRepository(context);
            List<ScheduleRow> rows = reopened.schedules(pet.id);
            assertTrue(rows.stream().anyMatch(row -> id.equals(row.id)));
            reopened.addSchedule(id, pet.id, "grooming",
                    "[테스트] 케어 DB 저장 확인", "자동 저장·재조회 검증용", date);
            assertEquals(1, reopened.schedules(pet.id).stream().filter(row -> id.equals(row.id)).count());
        } finally {
            repository.deleteTestSchedule(id, pet.id);
        }
        assertFalse(repository.schedules(pet.id).stream().anyMatch(row -> id.equals(row.id)));
    }
}
