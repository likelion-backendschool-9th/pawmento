package com.pawmento.map.adapter.in.web;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class WalkPhotoImage {
	private static final int MAX_INPUT_BYTES = 2 * 1024 * 1024;
	private static final int MAX_SIDE = 1280;

	private WalkPhotoImage() {}

	static byte[] normalize(String encoded) {
		if (encoded == null) return null;
		if (encoded.length() > ((MAX_INPUT_BYTES + 2) / 3) * 4) throw invalid();
		try {
			byte[] bytes = Base64.getDecoder().decode(encoded);
			if (bytes.length == 0 || bytes.length > MAX_INPUT_BYTES) throw invalid();
			try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
				var readers = ImageIO.getImageReaders(stream);
				if (!readers.hasNext()) throw invalid();
				var reader = readers.next();
				try {
					if (!reader.getFormatName().equalsIgnoreCase("jpeg") && !reader.getFormatName().equalsIgnoreCase("png")) throw invalid();
					reader.setInput(stream, true, true);
					int width = reader.getWidth(0);
					int height = reader.getHeight(0);
					if (width <= 0 || height <= 0 || (long) width * height > 40_000_000) throw invalid();
					int step = Math.max(1, (Math.max(width, height) + MAX_SIDE - 1) / MAX_SIDE);
					var parameters = reader.getDefaultReadParam();
					parameters.setSourceSubsampling(step, step, 0, 0);
					var image = reader.read(0, parameters);
					int orientation = jpegOrientation(bytes);
					var output = new BufferedImage(
							orientation >= 5 ? image.getHeight() : image.getWidth(),
							orientation >= 5 ? image.getWidth() : image.getHeight(), BufferedImage.TYPE_INT_RGB);
					var graphics = output.createGraphics();
					try {
						graphics.setColor(Color.WHITE);
						graphics.fillRect(0, 0, output.getWidth(), output.getHeight());
						graphics.drawImage(image, orientationTransform(orientation, image.getWidth(), image.getHeight()), null);
					} finally {
						graphics.dispose();
					}
					var result = new ByteArrayOutputStream();
					if (!ImageIO.write(output, "jpeg", result)) throw invalid();
					return result.toByteArray();
				} finally {
					reader.dispose();
				}
			}
		} catch (IllegalArgumentException | IOException failure) {
			throw invalid();
		}
	}

	private static java.awt.geom.AffineTransform orientationTransform(int orientation, int width, int height) {
		return switch (orientation) {
			case 2 -> new java.awt.geom.AffineTransform(-1, 0, 0, 1, width, 0);
			case 3 -> new java.awt.geom.AffineTransform(-1, 0, 0, -1, width, height);
			case 4 -> new java.awt.geom.AffineTransform(1, 0, 0, -1, 0, height);
			case 5 -> new java.awt.geom.AffineTransform(0, 1, 1, 0, 0, 0);
			case 6 -> new java.awt.geom.AffineTransform(0, 1, -1, 0, height, 0);
			case 7 -> new java.awt.geom.AffineTransform(0, -1, -1, 0, height, width);
			case 8 -> new java.awt.geom.AffineTransform(0, -1, 1, 0, 0, width);
			default -> new java.awt.geom.AffineTransform();
		};
	}

	private static int jpegOrientation(byte[] bytes) {
		if (bytes.length < 4 || (bytes[0] & 255) != 255 || (bytes[1] & 255) != 216) return 1;
		var jpeg = ByteBuffer.wrap(bytes);
		int cursor = 2;
		while (cursor + 4 <= bytes.length && (bytes[cursor++] & 255) == 255) {
			while (cursor < bytes.length && (bytes[cursor] & 255) == 255) cursor++;
			if (cursor + 3 > bytes.length) break;
			int marker = bytes[cursor++] & 255;
			if (marker == 218 || marker == 217) break;
			int length = Short.toUnsignedInt(jpeg.getShort(cursor));
			if (length < 2 || length > bytes.length - cursor) break;
			int data = cursor + 2;
			if (marker == 225 && length >= 16 && jpeg.getInt(data) == 0x45786966
					&& jpeg.getShort(data + 4) == 0) {
				return tiffOrientation(ByteBuffer.wrap(bytes, data + 6, length - 8).slice());
			}
			cursor += length;
		}
		return 1;
	}

	private static int tiffOrientation(ByteBuffer tiff) {
		short order = tiff.getShort(0);
		if (order == 0x4949) tiff.order(ByteOrder.LITTLE_ENDIAN);
		else if (order != 0x4d4d) return 1;
		if (tiff.getShort(2) != 42) return 1;
		int directory = tiff.getInt(4);
		if (directory < 8 || directory > tiff.limit() - 2) return 1;
		int count = Short.toUnsignedInt(tiff.getShort(directory));
		for (int offset = directory + 2; count-- > 0 && offset <= tiff.limit() - 12; offset += 12) {
			if (tiff.getShort(offset) == 0x0112 && tiff.getShort(offset + 2) == 3 && tiff.getInt(offset + 4) == 1) {
				int value = tiff.getShort(offset + 8);
				return value >= 1 && value <= 8 ? value : 1;
			}
		}
		return 1;
	}

	private static ResponseStatusException invalid() {
		return new ResponseStatusException(HttpStatus.BAD_REQUEST, "2MB 이하의 JPG 또는 PNG 사진을 선택해 주세요.");
	}
}
