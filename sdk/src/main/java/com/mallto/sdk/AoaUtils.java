package com.mallto.sdk;

import java.util.Random;

public class AoaUtils {
	public static byte[] hexStringToBytes(String hex) {
		int len = hex.length();
		byte[] data = new byte[len / 2];
		for (int i = 0; i < len; i += 2) {
			data[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4)
				+ Character.digit(hex.charAt(i + 1), 16));
		}
		return data;
	}


	public static String getAoaData(byte[] userIdentifier) {

		byte xx1 = 0x00;
		byte xx2 = MotionDetector.INSTANCE.getMotionStateXX2ForAoa();

		byte xx3 = userIdentifier[0];
		byte xx4 = userIdentifier[1];
		byte xx5 = userIdentifier[2];

		byte checkSum = (byte) (0x1B + 0x03 + xx1 + xx2 + xx3 + xx4 + xx5);
		String cte = "50bd84b1329f149ddd6fd3100f38722da85ec258";
		StringBuilder sb = new StringBuilder();
//		sb.append("000000");// 忽略
		sb.append("03");// 固定标识
		sb.append(String.format("%02x", xx1 & 0xFF)); // 0xXX1
		sb.append(String.format("%02x", xx2 & 0xFF)); // 0xXX2
		sb.append(String.format("%02x", xx3 & 0xFF)); // 0xXX3
		sb.append(String.format("%02x", xx4 & 0xFF)); // 0xXX4
		sb.append(String.format("%02x", xx5 & 0xFF)); // 0xXX5
		sb.append(String.format("%02x", checkSum & 0xFF)); // checksum
		sb.append(cte); // CTE

		return sb.toString();
	}

	public static String hexRandom(int length) {
		String hexValues = "0123456789abcdef";
		StringBuilder result = new StringBuilder();
		Random random = new Random();

		for (int i = 0; i < length; i++) {
			int index = random.nextInt(hexValues.length());
			result.append(hexValues.charAt(index));
		}

		return result.toString();
	}

	/**
	 * // 示例调用
	 * String result = checksumFunc("1A", "2B", "3C", "4D", "5E", "6F", "7A");
	 * System.out.println(result); // 输出结果
	 *
	 * @param hex1
	 * @param hex2
	 * @param hex3
	 * @param hex4
	 * @param deviceIdFromServer
	 * @return
	 */
	public static String checksumFunc(String hex1, String hex2, String hex3, String hex4, String deviceIdFromServer) {
		// 将十六进制字符串转换为十进制数字
		int dec1 = Integer.parseInt(hex1, 16);
		int dec2 = Integer.parseInt(hex2, 16);
		int dec3 = Integer.parseInt(hex3, 16);
		int dec4 = Integer.parseInt(hex4, 16);
		int dec5 = Integer.parseInt(deviceIdFromServer.substring(0, 2), 16);
		int dec6 = Integer.parseInt(deviceIdFromServer.substring(2, 4), 16);
		int dec7 = Integer.parseInt(deviceIdFromServer.substring(4, 6), 16);

		// 进行加法运算
		int result = dec1 + dec2 + dec3 + dec4 + dec5 + dec6 + dec7;

		// 将结果转换回十六进制字符串
		String hexResult = Integer.toHexString(result).toUpperCase();

		// 返回结果的最后两位
		return hexResult.length() > 2 ? hexResult.substring(hexResult.length() - 2) : hexResult;
	}

}
