package com.example.petlog.feature.care.ui;

import android.app.Application;
import android.util.Base64;
import androidx.lifecycle.AndroidViewModel;
import com.example.petlog.BuildConfig;
import com.example.petlog.core.auth.SessionManager;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CarePreviewViewModel extends AndroidViewModel {
    enum Category {
        WALK("산책·운동", "🐾"), GROOMING("미용·위생", "✂️"),
        MEDICAL("의료·투약", "✚"), FOOD("식사·영양", "🍽"), OTHER("기타", "♡");

        final String label;
        final String icon;

        Category(String label, String icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    enum Period {
        DAILY("매일", "오늘"), WEEKLY("매주", "이번 주"), MONTHLY("매월", "이번 달");

        final String label;
        final String caption;

        Period(String label, String caption) {
            this.label = label;
            this.caption = caption;
        }

        LocalDate start(LocalDate today) {
            switch (this) {
                case WEEKLY: return today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case MONTHLY: return today.withDayOfMonth(1);
                default: return today;
            }
        }
    }

    static final class Routine {
        final String databaseId;
        final Category category;
        final String title;
        final String note;
        final Period period;
        final int target;
        String preferredTime;
        private final Map<LocalDate, Integer> checks = new HashMap<>();

        Routine(Category category, String title, String note, Period period, int target) {
            this(null, category, title, note, period, target);
        }

        Routine(String databaseId, Category category, String title, String note, Period period, int target) {
            this.databaseId = databaseId;
            this.category = category;
            this.title = title;
            this.note = note;
            this.period = period;
            this.target = target;
        }

        int count(LocalDate today) {
            LocalDate start = period.start(today);
            int total = 0;
            for (Map.Entry<LocalDate, Integer> check : checks.entrySet()) {
                if (!check.getKey().isBefore(start) && !check.getKey().isAfter(today)) {
                    total += check.getValue();
                }
            }
            return total;
        }

        int checkedOn(LocalDate date) {
            return checks.getOrDefault(date, 0);
        }

        void complete(LocalDate today) {
            if (count(today) < target) checks.put(today, checkedOn(today) + 1);
        }

        void addStoredCheck(LocalDate date) {
            checks.put(date, checkedOn(date) + 1);
        }

        void undo(LocalDate today) {
            int count = checkedOn(today);
            if (count == 1) checks.remove(today);
            else if (count > 1) checks.put(today, count - 1);
        }

        boolean hasValidChecks() {
            if (checks == null) return false;
            for (Map.Entry<LocalDate, Integer> check : checks.entrySet()) {
                if (check.getKey() == null || check.getValue() == null || check.getValue() < 1) {
                    return false;
                }
            }
            return true;
        }
    }

    static final class Schedule {
        final Category category;
        final String title;
        final String note;
        final LocalDate date;
        final boolean monthly;
        String time;

        Schedule(Category category, String title, String note, LocalDate date, boolean monthly) {
            this.category = category;
            this.title = title;
            this.note = note;
            this.date = date;
            this.monthly = monthly;
        }

        LocalDate nextDate(LocalDate today) {
            if (!date.isBefore(today)) return date;
            if (!monthly) return date;
            YearMonth month = YearMonth.from(today);
            LocalDate occurrence = inMonth(month);
            return occurrence.isBefore(today) ? inMonth(month.plusMonths(1)) : occurrence;
        }

        private LocalDate inMonth(YearMonth month) {
            return month.atDay(Math.min(date.getDayOfMonth(), month.lengthOfMonth()));
        }
    }

    static final class Pet {
        final String name;
        final List<Routine> routines = new ArrayList<>();
        final List<Schedule> schedules = new ArrayList<>();

        Pet(String name) {
            this.name = name;
        }
    }

    final List<Pet> pets = new ArrayList<>();
    int selectedPet;
    private CareLocalStore store;
    private String loadedScope;

    public CarePreviewViewModel(Application application) {
        super(application);
    }

    void loadForCurrentAccount() throws IOException {
        String scope = accountScope();
        if (scope.equals(loadedScope)) return;
        CareLocalStore nextStore = new CareLocalStore(new File(getApplication().getNoBackupFilesDir(),
                "care-local-v1-" + scope + ".json"));
        CareLocalStore.State state = nextStore.load();
        if (state == null) {
            state = sampleState();
            nextStore.save(state);
        }
        apply(state);
        store = nextStore;
        loadedScope = scope;
    }

    void change(Runnable mutation) throws IOException {
        if (store == null) throw new IOException("Care storage is not loaded");
        String before = store.encode(state());
        mutation.run();
        try {
            store.save(state());
        } catch (IOException error) {
            apply(store.decode(before));
            throw error;
        }
    }

    private CareLocalStore.State state() {
        CareLocalStore.State state = new CareLocalStore.State();
        state.selectedPet = selectedPet;
        state.pets.addAll(pets);
        return state;
    }

    private void apply(CareLocalStore.State state) {
        pets.clear();
        pets.addAll(state.pets);
        selectedPet = state.selectedPet;
    }

    private String accountScope() throws IOException {
        String user = "preview";
        SessionManager.Session session = new SessionManager(getApplication()).read();
        if (session != null) {
            try {
                String[] parts = session.getAccessToken().split("\\.");
                JSONObject claims = new JSONObject(new String(Base64.decode(parts[1],
                        Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8));
                user = claims.getString("sub");
                if (user.isEmpty()) throw new IllegalStateException("Missing user");
            } catch (Exception error) {
                throw new IOException("Cannot identify care storage account", error);
            }
        } else if (!BuildConfig.LOCAL_PREVIEW) {
            throw new IOException("Sign in is required");
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(
                    (BuildConfig.SUPABASE_URL + "|" + user).getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder();
            for (byte part : hash) name.append(String.format(java.util.Locale.ROOT, "%02x", part & 255));
            return name.toString();
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IOException(error);
        }
    }

    private CareLocalStore.State sampleState() {
        CareLocalStore.State state = new CareLocalStore.State();
        LocalDate today = LocalDate.now();
        Pet bori = new Pet("보리");
        Routine breakfast = new Routine(Category.FOOD, "아침 사료 주기", "", Period.DAILY, 1);
        breakfast.complete(today);
        bori.routines.add(breakfast);
        bori.routines.add(new Routine(Category.GROOMING, "저녁 양치", "", Period.DAILY, 1));
        Routine walk = new Routine(Category.WALK, "산책", "", Period.WEEKLY, 5);
        walk.complete(today);
        walk.complete(today);
        bori.routines.add(walk);
        bori.routines.add(new Routine(Category.GROOMING, "발톱 정리", "", Period.MONTHLY, 1));
        bori.schedules.add(new Schedule(Category.GROOMING, "미용 예약", "예약 시간 14:00",
                today.plusDays(4), false));
        bori.schedules.add(new Schedule(Category.MEDICAL, "동물병원 방문", "",
                today.plusDays(11), false));
        state.pets.add(bori);
        state.pets.add(new Pet("초코"));
        return state;
    }
}
