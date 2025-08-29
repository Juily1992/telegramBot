package pro.sky.telegrambot.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.ParseMode;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;
import pro.sky.telegrambot.model.NotificationTask;
import pro.sky.telegrambot.repository.NotificationTaskRepository;
import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.scheduling.annotation.Scheduled;

@Service
public class TelegramBotUpdatesListener extends TelegramLongPollingBot {

    private Logger logger = LoggerFactory.getLogger(TelegramBotUpdatesListener.class);

    @Autowired
    private NotificationTaskRepository notificationTaskRepository;

    @Value("${telegram.bot.token}")
    private String botToken;

    @Value("${telegram.bot.username}")
    private String botUsername;

    @PostConstruct
    public void registerBot() {
        try {
            TelegramBotsApi botsApi = new TelegramBotsApi(DefaultBotSession.class);
            botsApi.registerBot(this); // регистрируем текущий экземпляр
            logger.info("✅ Бот @{} успешно зарегистрирован в Telegram API", botUsername);
        } catch (TelegramApiException e) {
            logger.error("❌ Ошибка при регистрации бота", e);
            throw new RuntimeException("Не удалось зарегистрировать бота", e);
        }
    }

    @Override
    public void onUpdateReceived(Update update) {
        logger.info("Processing update: {}", update);

        if (update.hasMessage() && update.getMessage().hasText()) {
            String text = update.getMessage().getText();
            Long chatId = update.getMessage().getChatId();

            // 1. Обработка команды /start
            if ("/start".equals(text)) {
                SendMessage sendMessage = new SendMessage();
                sendMessage.setChatId(chatId.toString());
                sendMessage.setText("Привет! 👋\n" +
                        "Я — бот для напоминаний.\n" +
                        "Отправь сообщение в формате:\n" +
                        "```\n" +
                        "01.01.2025 12:00 Сделать домашку\n" +
                        "```");
                sendMessage.setParseMode(ParseMode.MARKDOWN);
                try {
                    execute(sendMessage);
                } catch (TelegramApiException e) {
                    logger.error("Ошибка при отправке /start", e);
                }
                return; // завершаем обработку, чтобы не мешало другим проверкам
            }

            // 2. Парсинг напоминания: "ДД.ММ.ГГГГ ЧЧ:ММ Текст напоминания"
            Pattern pattern = Pattern.compile("(\\d{2}\\.\\d{2}\\.\\d{4}\\s\\d{2}:\\d{2})(\\s+)(.+)");
            Matcher matcher = pattern.matcher(text);

            if (matcher.matches()) {
                String dateTimeStr = matcher.group(1).trim(); // дата и время
                String message = matcher.group(3).trim();     // текст напоминания

                // Формат даты: ДД.ММ.ГГГГ ЧЧ:ММ
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

                LocalDateTime notificationDate;
                try {
                    notificationDate = LocalDateTime.parse(dateTimeStr, formatter);
                } catch (Exception e) {
                    sendErrorMessage(chatId, "❌ Неверный формат даты!\n" +
                            "Используй: `ДД.ММ.ГГГГ ЧЧ:ММ`\n" +
                            "Например: `05.04.2025 18:30`" );
                    return;
                }

                // Проверка: дата не в прошлом
                if (notificationDate.isBefore(LocalDateTime.now())) {
                    sendErrorMessage(chatId, "⏰ Нельзя ставить напоминание в прошлом!");
                    return;
                }

                // Создаём и сохраняем задачу
                NotificationTask task = new NotificationTask();
                task.setChatId(chatId);
                task.setMessage(message);
                task.setNotificationDate(notificationDate);
                // 🔹 Лог: перед сохранением
                logger.info("🔵 Пытаюсь сохранить напоминание: chatId={}, message={}, date={}",
                        chatId, message, notificationDate);

                try {
                    notificationTaskRepository.save(task);
                    notificationTaskRepository.flush();

                    // 🔹 Лог: после успешного сохранения
                    logger.info("✅ Задача сохранена в БД с ID={}", task.getId());

                    SendMessage response = new SendMessage();
                    response.setChatId(chatId.toString());
                    response.setText("✅ Напоминание сохранено!\n" +
                            "📅 Дата: " + dateTimeStr + "\n" +
                            "💬 Текст: " + message);
                    response.setParseMode(ParseMode.MARKDOWN);

                    execute(response);
                } catch (TelegramApiException e) {
                    logger.error("Ошибка при отправке подтверждения", e);
                }
            }
        }
    }

    private void sendErrorMessage(Long chatId, String text) {
        sendErrorMessage(chatId, text, null);
    }

    private void sendErrorMessage(Long chatId, String text, ParseMode parseMode) {
        SendMessage error = new SendMessage();
        error.setChatId(chatId.toString());
        error.setText(text);
        if (parseMode != null) {
            error.setParseMode(parseMode.toString());
        }
        try {
            execute(error);
        } catch (TelegramApiException e) {
            logger.error("Не удалось отправить сообщение об ошибке", e);
        }
    }

    @Scheduled(cron = "0 */1 * * * *") // Каждую минуту
    @Transactional
    public void sendScheduledNotifications() {
        logger.info("Запуск проверки напоминаний...");

        // Обрезаем текущее время до минут: 2025-04-05 12:30:45.123 → 2025-04-05 12:30:00
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);

        // Ищем все напоминания на эту минуту
        List<NotificationTask> tasks = notificationTaskRepository.findByNotificationDate(now);

        if (tasks.isEmpty()) {
            logger.info("Нет напоминаний для отправки на {}", now);
            return;
        }

        logger.info("Найдено {} напоминаний для отправки", tasks.size());

        for (NotificationTask task : tasks) {
            try {
                SendMessage message = new SendMessage();
                message.setChatId(task.getChatId().toString());
                message.setText("⏰ Напоминаю!\n\n" + task.getMessage());
                message.setParseMode(ParseMode.MARKDOWN);

                execute(message);
                logger.info("✅ Отправлено напоминание: {} (chatId: {})", task.getMessage(), task.getChatId());

                // Удаляем отправленное напоминание (или можно пометить как isSent)
                notificationTaskRepository.delete(task);

            } catch (TelegramApiException e) {
                logger.error("❌ Не удалось отправить напоминание для chatId={}", task.getChatId(), e);
            }
        }
    }

    @Override
    public String getBotUsername() {
        return botUsername; // например: "AskMeSomth_Bot"
    }

    @Override
    public String getBotToken() {
        return botToken; // твой токен
    }
}