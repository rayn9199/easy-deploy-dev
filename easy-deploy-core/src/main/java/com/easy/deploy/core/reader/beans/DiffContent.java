package com.easy.deploy.core.reader.beans;

/**
 * 代码差异内容
 *
 * 存储文件的旧版本和新版本内容，用于左右分栏对比显示
 */
public class DiffContent {

    /**
     * 旧版本内容（修改前）
     */
    private String oldContent;

    /**
     * 新版本内容（修改后）
     */
    private String newContent;

    /**
     * 旧版本标题（如 "HEAD" 或 "r123"）
     */
    private String oldTitle;

    /**
     * 新版本标题（如 "Working Copy" 或 "r124"）
     */
    private String newTitle;

    public DiffContent() {
    }

    public DiffContent(String oldContent, String newContent, String oldTitle, String newTitle) {
        this.oldContent = oldContent;
        this.newContent = newContent;
        this.oldTitle = oldTitle;
        this.newTitle = newTitle;
    }

    public String getOldContent() {
        return oldContent;
    }

    public void setOldContent(String oldContent) {
        this.oldContent = oldContent;
    }

    public String getNewContent() {
        return newContent;
    }

    public void setNewContent(String newContent) {
        this.newContent = newContent;
    }

    public String getOldTitle() {
        return oldTitle;
    }

    public void setOldTitle(String oldTitle) {
        this.oldTitle = oldTitle;
    }

    public String getNewTitle() {
        return newTitle;
    }

    public void setNewTitle(String newTitle) {
        this.newTitle = newTitle;
    }
}
