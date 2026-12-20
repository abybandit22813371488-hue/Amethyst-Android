package net.kdt.pojavlaunch.fragments;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import net.kdt.pojavlaunch.Tools;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * Local skin library for Sakura. Stores a standard Minecraft skin PNG and previews it
 * in the launcher. Applying it to a multiplayer player requires a compatible skin mod/service.
 */
public class SakuraSkinsFragment extends Fragment {
    private static final long MAX_SKIN_BYTES = 5L * 1024L * 1024L;
    private ImageView preview;
    private TextView status;

    private final ActivityResultLauncher<String> skinPicker =
            registerForActivityResult(new ActivityResultContracts.GetContent(), this::importSkin);

    @Nullable
    @Override
    public View onCreateView(@NonNull android.view.LayoutInflater inflater,
                             @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        ScrollView scroll = new ScrollView(requireContext());
        LinearLayout content = new LinearLayout(requireContext());
        content.setOrientation(LinearLayout.VERTICAL);
        int padding = dp(20);
        content.setPadding(padding, padding, padding, padding);
        scroll.addView(content);

        TextView title = new TextView(requireContext());
        title.setText("🌸 Скины Sakura");
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        content.addView(title, matchWrap());

        TextView description = new TextView(requireContext());
        description.setText("Выбери PNG-скин Minecraft. Sakura сохранит его локально и покажет предпросмотр.");
        description.setTextSize(14);
        description.setPadding(0, dp(12), 0, dp(16));
        content.addView(description, matchWrap());

        preview = new ImageView(requireContext());
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setAdjustViewBounds(true);
        preview.setMinimumHeight(dp(220));
        content.addView(preview, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240)));

        status = new TextView(requireContext());
        status.setTextSize(13);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(12), 0, dp(12));
        content.addView(status, matchWrap());

        Button choose = new Button(requireContext());
        choose.setText("Выбрать PNG-скин");
        choose.setOnClickListener(v -> skinPicker.launch("image/png"));
        content.addView(choose, matchWrap());

        Button remove = new Button(requireContext());
        remove.setText("Удалить выбранный скин");
        remove.setOnClickListener(v -> removeSkin());
        content.addView(remove, matchWrap());

        TextView note = new TextView(requireContext());
        note.setText("Важно: это локальная библиотека и предпросмотр. В обычном офлайн Minecraft выбранный скин сам по себе не заменяет текстуру игрока. Для отображения в игре нужен совместимый клиентский мод или серверная система скинов.");
        note.setTextSize(12);
        note.setPadding(0, dp(18), 0, 0);
        content.addView(note, matchWrap());

        refreshSkin();
        return scroll;
    }

    private void importSkin(@Nullable Uri uri) {
        if (uri == null) return;
        File target = getSkinFile();
        File temporary = new File(target.getParentFile(), "skin.png.tmp");
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream input = requireContext().getContentResolver().openInputStream(uri)) {
                if (input == null) throw new IllegalArgumentException("Не удалось открыть изображение");
                BitmapFactory.decodeStream(input, null, bounds);
            }
            int width = bounds.outWidth;
            int height = bounds.outHeight;
            boolean validDimensions = width >= 64 && height >= 32 && width <= 1024 &&
                    height <= 1024 && (width == height || width == height * 2) &&
                    width % 64 == 0 && height % 32 == 0;
            if (!validDimensions) {
                throw new IllegalArgumentException("Нужен PNG-скин Minecraft 64×64 или 64×32 (допускается увеличенный размер)");
            }

            if (!target.getParentFile().exists() && !target.getParentFile().mkdirs()) {
                throw new IllegalStateException("Не удалось создать папку скинов");
            }
            long copied = 0;
            try (InputStream input = requireContext().getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (input == null) throw new IllegalArgumentException("Не удалось прочитать изображение");
                byte[] buffer = new byte[8192];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    copied += read;
                    if (copied > MAX_SKIN_BYTES) throw new IllegalArgumentException("PNG слишком большой (лимит 5 МБ)");
                    output.write(buffer, 0, read);
                }
                output.flush();
                output.getFD().sync();
            }

            Bitmap check = BitmapFactory.decodeFile(temporary.getAbsolutePath());
            if (check == null) throw new IllegalArgumentException("Файл не является корректным PNG");
            check.recycle();

            if (target.exists() && !target.delete()) throw new IllegalStateException("Не удалось заменить старый скин");
            if (!temporary.renameTo(target)) throw new IllegalStateException("Не удалось сохранить скин");
            refreshSkin();
            Toast.makeText(requireContext(), "Скин сохранён в Sakura", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            temporary.delete();
            Toast.makeText(requireContext(), e.getMessage() == null ? "Не удалось загрузить скин" : e.getMessage(),
                    Toast.LENGTH_LONG).show();
        }
    }

    private void refreshSkin() {
        if (preview == null || status == null) return;
        File skin = getSkinFile();
        if (skin.isFile() && skin.length() > 0) {
            Bitmap bitmap = BitmapFactory.decodeFile(skin.getAbsolutePath());
            if (bitmap != null) {
                preview.setImageBitmap(bitmap);
                status.setText("Выбранный скин: " + bitmap.getWidth() + "×" + bitmap.getHeight());
                return;
            }
        }
        preview.setImageDrawable(null);
        status.setText("Скин пока не выбран");
    }

    private void removeSkin() {
        File skin = getSkinFile();
        if (skin.exists() && !skin.delete()) {
            Toast.makeText(requireContext(), "Не удалось удалить файл скина", Toast.LENGTH_SHORT).show();
            return;
        }
        refreshSkin();
    }

    private File getSkinFile() {
        return new File(new File(Tools.DIR_GAME_NEW, "sakura"), "skin.png");
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }
}
