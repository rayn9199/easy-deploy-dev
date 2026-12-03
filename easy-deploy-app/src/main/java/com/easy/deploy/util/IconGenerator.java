package com.easy.deploy.util;

import com.easy.deploy.core.i18n.Messages;

import javafx.embed.swing.SwingFXUtils;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * 图标生成工具类
 * 用于生成应用程序图标
 */
public class IconGenerator {

    /**
     * 生成应用程序图标
     */
    public static void generateAppIcon(String outputPath) {
        try {
            // 创建一个画布来绘制图标
            Canvas canvas = new Canvas(64, 64);
            GraphicsContext gc = canvas.getGraphicsContext2D();

            // 绘制背景
            gc.setFill(Color.LIGHTBLUE);
            gc.fillRect(0, 0, 64, 64);

            // 绘制文字 "ED"
            gc.setFill(Color.DARKBLUE);
            gc.setFont(javafx.scene.text.Font.font("Arial", javafx.scene.text.FontWeight.BOLD, 32));
            gc.fillText("ED", 16, 42);

            // 绘制边框
            gc.setStroke(Color.DARKBLUE);
            gc.setLineWidth(2);
            gc.strokeRect(1, 1, 62, 62);

            // 转换为 BufferedImage 并保存
            Image snapshot = canvas.snapshot(null, null);
            BufferedImage bufferedImage = SwingFXUtils.fromFXImage(snapshot, null);

            File outputFile = new File(outputPath);
            ImageIO.write(bufferedImage, "png", outputFile);

            System.out.println(Messages.get("ui.iconGenerated", outputPath));
        } catch (IOException e) {
            System.err.println(Messages.get("ui.iconGenerateFailed", e.getMessage()));
        }
    }

    /**
     * 生成不同尺寸的图标
     */
    public static void generateAllIcons(String outputDir) {
        String[] sizes = {"16", "32", "64", "128", "256"};
        for (String size : sizes) {
            generateIconOfSize(outputDir, Integer.parseInt(size));
        }
    }

    /**
     * 生成指定尺寸的图标
     */
    private static void generateIconOfSize(String outputDir, int size) {
        try {
            // 创建一个画布来绘制图标
            Canvas canvas = new Canvas(size, size);
            GraphicsContext gc = canvas.getGraphicsContext2D();

            // 绘制背景
            gc.setFill(Color.LIGHTBLUE);
            gc.fillRect(0, 0, size, size);

            // 根据尺寸调整字体大小
            double fontSize = Math.max(8, size / 2.0);
            gc.setFill(Color.DARKBLUE);
            gc.setFont(javafx.scene.text.Font.font("Arial", javafx.scene.text.FontWeight.BOLD, fontSize));
            
            // 绘制文字 "ED"
            String text = "ED";
            double textX = size * 0.25;
            double textY = size * 0.7;
            gc.fillText(text, textX, textY);

            // 绘制边框
            gc.setStroke(Color.DARKBLUE);
            gc.setLineWidth(Math.max(1, size / 32.0));
            gc.strokeRect(1, 1, size - 2, size - 2);

            // 转换为 BufferedImage 并保存
            Image snapshot = canvas.snapshot(null, null);
            BufferedImage bufferedImage = SwingFXUtils.fromFXImage(snapshot, null);

            String outputPath = outputDir + "/app_icon_" + size + ".png";
            File outputFile = new File(outputPath);
            ImageIO.write(bufferedImage, "png", outputFile);

            System.out.println(Messages.get("ui.iconGenerated", outputPath));
        } catch (IOException e) {
            System.err.println(Messages.get("ui.iconGenerateFailed", e.getMessage()));
        }
    }

    public static void main(String[] args) {
        String outputDir = "src/main/resources/icons";
        new File(outputDir).mkdirs();
        
        // 生成主要图标
        generateAppIcon(outputDir + "/app_icon.png");
        
        // 生成不同尺寸的图标
        generateAllIcons(outputDir);
    }
}