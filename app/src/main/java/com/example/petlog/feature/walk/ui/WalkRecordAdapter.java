package com.example.petlog.feature.walk.ui;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.petlog.R;

import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.text.DateFormat;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Date;

// RecyclerView에 항목을 생성하고 데이터를 연결하는 Adapter
public class WalkRecordAdapter extends RecyclerView.Adapter<WalkRecordAdapter.WalkViewHolder> {
    // 목록 한 줄에 있는 화면 요소를 보관하고 재사용
    static class WalkViewHolder extends RecyclerView.ViewHolder {
        final TextView dateText;
        final TextView durationText;
        // 기록 한 건의 이동 거리를 표시할 TextView
        final TextView distanceText;

        // itemView는 item_walk_record.xml로 만든 한 줄의 화면
        WalkViewHolder(View itemView) {
            super(itemView);

            // 산책 날짜를 표시할 TextView
            dateText = itemView.findViewById(R.id.walk_record_date_text);
            // 산책 시간을 표시할 TextView
            durationText = itemView.findViewById(R.id.walk_record_duration_text);
            //이동 거리을 표시할 TextView
            distanceText = itemView.findViewById(R.id.walk_record_distance_text);
        }
    }

    // 목록에서 선택한 산책 기록을 Fragment에 전달할 콜백
    public interface OnRecordClickListener {

        // record는 사용자가 누른 항목의 산책 기록
        void onRecordClick(JsonObject record);
    }

    // Fragment에서 전달받은 클릭 콜백을 보관
    private OnRecordClickListener _onRecordClickListener;

    // Fragment가 기록 클릭 시 실행할 동작을 등록할 때 호출
    public void setOnRecordClickListener(OnRecordClickListener listener) {
        _onRecordClickListener = listener;
    }

    // 화면에 표시할 산책 기록 목록
    private final List<JsonObject> _records = new ArrayList<>();

    @NonNull
    @Override
    public WalkViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        // 항목 XML을 실제 화면 객체로 생성
        // 목록에 붙이는 작업은 RecyclerView가 하므로 false 전달
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_walk_record, parent, false);

        // 생성한 화면의 TextView들을 보관할 ViewHolder 반환
        return new WalkViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull WalkViewHolder holder, int position) {
        // position은 현재 표시할 항목의 위치이며 0부터 시작
        JsonObject record = _records.get(position);

        // 이 항목 전체를 누르면 해당 산책 기록을 콜백으로 전달
        holder.itemView.setOnClickListener(v -> {
            // Fragment에서 콜백을 등록했고 기록이 있을 때만 실행
            if (_onRecordClickListener != null && record != null) {
                _onRecordClickListener.onRecordClick(record);
            }
        });

        // 항목 화면은 재사용되므로 이전 내용을 비워둠
        holder.dateText.setText("");
        holder.durationText.setText("");
        holder.distanceText.setText("");

        // 거리 값이 있는 숫자 데이터일 때만 표시
        if (record != null &&
            record.has("distance_m") &&
            record.get("distance_m").isJsonPrimitive() &&
            record.getAsJsonPrimitive("distance_m").isNumber()) {

            double meters = record.get("distance_m").getAsDouble();

            // 잘못된 거리 값은 표시하지 않음
            if (!Double.isNaN(meters)
                    && !Double.isInfinite(meters)
                    && meters >= 0.0) {

                // DB의 미터 단위를 화면 표시용 km로 변환
                holder.distanceText.setText(String.format(
                        java.util.Locale.getDefault(),
                        "이동 거리: %.2f km",
                        meters / 1000.0
                ));
            }
        }


        // 시작 시각이 없으면 날짜를 표시하지 않음
        if (record == null ||
           !record.has("started_at") ||
            record.get("started_at").isJsonNull()) {
            return;
        }

        try {
            // DB의 시간 문자열을 읽음
            // EX) "2026-11-12T05:30:00+00:00"
            String startedAt = record.get("started_at").getAsString();

            // 시간대가 포함된 문자열을 실제 시점으로 변환
            Date startedDate = Date.from(OffsetDateTime.parse(startedAt).toInstant());

            // 기기에 설정된 시간대와 날짜·시간 형식으로 표시
            DateFormat formatter = DateFormat.getDateTimeInstance(
                    DateFormat.SHORT,
                    DateFormat.SHORT
            );

            holder.dateText.setText(formatter.format(startedDate));

            // 아래의 시·분·초 계산에서 사용할 경과 시간
            long elapsedMillis;

            if (record.has("elapsed_ms") && !record.get("elapsed_ms").isJsonNull()) {
                // 새 기록은 앱에서 실제로 측정해 저장한 값을 우선 사용
                elapsedMillis = record.get("elapsed_ms").getAsLong();

            }
            else {
                // elapsed_ms가 없는 기존 기록은 시작·종료 시각 차이로 계산
                if (!record.has("ended_at") || record.get("ended_at").isJsonNull()) {
                    return;
                }

                Date endedDate = Date.from(
                        OffsetDateTime.parse(
                                record.get("ended_at").getAsString()
                        ).toInstant()
                );

                elapsedMillis = endedDate.getTime() - startedDate.getTime();
            }

            // 종료가 시작보다 빠른 잘못된 기록은 표시하지 않음
            if (elapsedMillis < 0)
                return;

            // 밀리초를 초로 바꾸고 시·분·초로 분리
            long totalSeconds = elapsedMillis / 1000L;
            long hours = totalSeconds / 3600;
            long minutes = (totalSeconds % 3600) / 60;
            long seconds = totalSeconds % 60;

            // 계산한 시간을 화면에 표시
            holder.durationText.setText(String.format(
                    java.util.Locale.getDefault(),
                    "산책 시간: %02d:%02d:%02d",
                    hours,
                    minutes,
                    seconds
            ));

        } catch (DateTimeParseException | IllegalStateException
                 | UnsupportedOperationException | NumberFormatException error) {
            // 시간 데이터가 잘못된 경우 산책 시간은 표시하지 않음
            holder.durationText.setText("");
        }
    }

    @Override
    // 보관 중인 산책 기록 수만큼 목록 항목을 표시
    public int getItemCount() {return _records.size();}

    // Fragment에서 조회 결과를 전달할 때 호출
    public void setRecords(List<JsonObject> records) {
        // 이전 기록을 비우고 새 조회 결과로 교체
        _records.clear();

        if (records != null) {
            _records.addAll(records);
        }

        // 목록이 바뀌었으니 항목들을 다시 표시하도록 RecyclerView에 알림
        notifyDataSetChanged();
    }

}
