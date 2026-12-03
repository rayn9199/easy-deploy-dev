package com.easy.deploy.core.i18n;

import java.util.Locale;

/**
 * 可选的界面语言；code 保存在 setting.db 的 easy_current_env 表（env_type = 'language'）
 */
public enum EasyLanguage {

    /**
     * 跟随系统：系统语言为中文时用中文，其他用英文
     */
    SYSTEM("system"),
    ZH("zh"),
    EN("en");

    /**
     * 启动时的系统语言（在 Locale.setDefault 被修改前记录）
     */
    private static final Locale SYSTEM_LOCALE = Locale.getDefault();

    private final String code;

    EasyLanguage(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public Locale toLocale() {
        return switch (this) {
            case ZH -> Locale.SIMPLIFIED_CHINESE;
            case EN -> Locale.ENGLISH;
            case SYSTEM -> "zh".equals(SYSTEM_LOCALE.getLanguage()) ? Locale.SIMPLIFIED_CHINESE : Locale.ENGLISH;
        };
    }

    /**
     * 未知或为空时返回 SYSTEM
     */
    public static EasyLanguage fromCode(String code) {
        if (code != null) {
            for (EasyLanguage language : values()) {
                if (language.code.equalsIgnoreCase(code.trim())) {
                    return language;
                }
            }
        }
        return SYSTEM;
    }
}
