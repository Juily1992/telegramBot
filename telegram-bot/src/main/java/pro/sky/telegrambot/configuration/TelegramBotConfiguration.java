package pro.sky.telegrambot.configuration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.CommandLineRunner;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;


//@Configuration  // Важно: теперь это конфигурационный класс
//public class TelegramBotConfiguration implements CommandLineRunner {
//
//    @Autowired
//    private TelegramBotUpdatesListener telegramBotUpdatesListener;
//
//    @Override
//    public void run(String... args) {
//        try {
//            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
//            botsApi.registerBot(telegramBotUpdatesListener);
//            System.out.println("✅ Бот успешно зарегистрирован: @" + telegramBotUpdatesListener.getBotUsername());
//        } catch (TelegramApiException e) {
//            System.err.println("❌ Ошибка при регистрации бота: " + e.getMessage());
//            e.printStackTrace();
//        }
//    }
//}
