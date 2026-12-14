package br.com.rosielson.jarvisvideo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.provider.Settings;

/**
 * Recebe o disparo de um lembrete agendado (AlarmManager) e:
 * 1. posta a notificação "Mix — lembrete" (toque abre o app);
 * 2. grava o lembrete em SharedPreferences "jarvisvideo"
 *    ("lembrete_disparado" e "lembrete_disparado_ms") para a
 *    MainActivity falar o lembrete ao voltar para a frente.
 *
 * Extras esperados: "texto" (String) e "id" (int, vira o id da notificação).
 */
public class LembreteReceiver extends BroadcastReceiver {

    public static final String ACAO = "br.com.rosielson.jarvisvideo.LEMBRETE";

    private static final String CANAL = "lembretes";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String texto = intent != null ? intent.getStringExtra("texto") : null;
        if (texto == null || texto.trim().isEmpty()) texto = "Lembrete";
        int id = intent != null ? intent.getIntExtra("id", 1) : 1;
        if (id <= 0) id = 1;

        // A MainActivity lê isto ao voltar e fala o lembrete.
        ctx.getSharedPreferences("jarvisvideo", Context.MODE_PRIVATE)
                .edit()
                .putString("lembrete_disparado", texto)
                .putLong("lembrete_disparado_ms", System.currentTimeMillis())
                .apply();

        RegistroErros.evento(ctx, "lembrete", "disparou: " + Privacidade.resumo(texto));

        try {
            NotificationManager gerente =
                    (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            criarCanal(gerente);

            Intent abrir = new Intent(ctx, MainActivity.class);
            abrir.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TOP
                    | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            abrir.putExtra("lembrete_texto", texto);
            PendingIntent toque = PendingIntent.getActivity(ctx, id, abrir,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Notification notificacao = new Notification.Builder(ctx, CANAL)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Mix — lembrete")
                    .setContentText(texto)
                    .setStyle(new Notification.BigTextStyle().bigText(texto))
                    .setContentIntent(toque)
                    .setAutoCancel(true)
                    .setPriority(Notification.PRIORITY_HIGH)
                    .setCategory(Notification.CATEGORY_REMINDER)
                    .build();
            gerente.notify(id, notificacao);
        } catch (Throwable t) {
            // Sem permissão de notificação o aviso não aparece, mas o
            // lembrete já ficou gravado para a MainActivity falar.
            RegistroErros.registrar(ctx, "lembrete: notificação", t);
        }
    }

    private void criarCanal(NotificationManager gerente) {
        if (gerente.getNotificationChannel(CANAL) == null) {
            NotificationChannel canal = new NotificationChannel(
                    CANAL, "Lembretes do Mix", NotificationManager.IMPORTANCE_HIGH);
            canal.setDescription("Lembretes que você pediu para o Mix");
            canal.setSound(Settings.System.DEFAULT_NOTIFICATION_URI,
                    Notification.AUDIO_ATTRIBUTES_DEFAULT);
            canal.enableVibration(true);
            gerente.createNotificationChannel(canal);
        }
    }
}
