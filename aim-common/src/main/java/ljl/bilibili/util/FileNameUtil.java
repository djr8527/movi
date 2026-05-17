package ljl.bilibili.util;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public class FileNameUtil {
    public static String convertResumableToUuid(String resumableFilename) {
        String extension = "";
        Matcher matcher = Pattern.compile("\\.([^.-]+)-\\d+-\\d+$")
                .matcher(resumableFilename);
        if (matcher.find()) {
            extension = "." + matcher.group(1);
        }

        String datePath = LocalDate.now().format(
                DateTimeFormatter.ofPattern("yyyy-MM-dd")
        );
        return UUID.randomUUID() +"-" + datePath + extension;
    }

}
