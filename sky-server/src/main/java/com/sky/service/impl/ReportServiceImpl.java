package com.sky.service.impl;

import com.sky.dto.GoodsSalesDTO;
import com.sky.entity.Orders;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.UserMapper;
import com.sky.service.ReportService;
import com.sky.service.WorkspaceService;
import com.sky.vo.BusinessDataVO;
import com.sky.vo.OrderReportVO;
import com.sky.vo.SalesTop10ReportVO;
import com.sky.vo.TurnoverReportVO;
import com.sky.vo.UserReportVO;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class ReportServiceImpl implements ReportService {

    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private UserMapper userMapper;
    @Autowired
    private WorkspaceService workspaceService;

    /**
     * 统计营业额
     * @param begin
     * @param end
     * @return
     */
    @Override
    public TurnoverReportVO getTurnoverStatistics(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        List<Double> turnoverList = new ArrayList<>();
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            dateList.add(date);
            Map<String, Object> map = new HashMap<>();
            map.put("beginTime", date.atStartOfDay());
            map.put("endTime", date.plusDays(1).atStartOfDay());
            map.put("status", Orders.COMPLETED);
            turnoverList.add(orderMapper.sumByMap(map));
        }

        return TurnoverReportVO
                .builder()
                .dateList(StringUtils.join(dateList,","))
                .turnoverList(StringUtils.join(turnoverList,","))
                .build();
    }

    /**
     * 用户统计
     * @param begin
     * @param end
     * @return
     */
    @Override
    @Transactional(readOnly = true)
    public UserReportVO getUserStatistics(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        List<Integer> newUserList = new ArrayList<>();
        List<Integer> totalUserList = new ArrayList<>();

        // 先统计开始日期之前的用户，再逐日累加。
        int totalUsers = userMapper.countByTime(null, begin.atStartOfDay());
        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            int newUsers = userMapper.countByTime(date.atStartOfDay(), date.plusDays(1).atStartOfDay());
            totalUsers += newUsers;
            dateList.add(date);
            newUserList.add(newUsers);
            totalUserList.add(totalUsers);
        }

        return UserReportVO.builder()
                .dateList(StringUtils.join(dateList, ","))
                .newUserList(StringUtils.join(newUserList, ","))
                .totalUserList(StringUtils.join(totalUserList, ","))
                .build();
    }

    /**
     * 订单统计
     */
    @Override
    @Transactional(readOnly = true)
    public OrderReportVO getOrderStatics(LocalDate begin, LocalDate end) {
        List<LocalDate> dateList = new ArrayList<>();
        List<Integer> orderCountList = new ArrayList<>();
        List<Integer> validOrderCountList = new ArrayList<>();
        int totalOrderCount = 0;
        int validOrderCount = 0;

        for (LocalDate date = begin; !date.isAfter(end); date = date.plusDays(1)) {
            LocalDateTime beginTime = date.atStartOfDay();
            LocalDateTime endTime = date.plusDays(1).atStartOfDay();
            int count = orderMapper.countByTimeAndStatus(beginTime, endTime, null);
            int validCount = orderMapper.countByTimeAndStatus(beginTime, endTime, Orders.COMPLETED);
            dateList.add(date);
            orderCountList.add(count);
            validOrderCountList.add(validCount);
            totalOrderCount += count;
            validOrderCount += validCount;
        }

        double completionRate = totalOrderCount == 0 ? 0.0 : (double) validOrderCount / totalOrderCount;
        return OrderReportVO.builder()
                .dateList(StringUtils.join(dateList, ","))
                .orderCountList(StringUtils.join(orderCountList, ","))
                .validOrderCountList(StringUtils.join(validOrderCountList, ","))
                .totalOrderCount(totalOrderCount)
                .validOrderCount(validOrderCount)
                .orderCompletionRate(completionRate)
                .build();
    }

    /**
     * 销量排名前十
     */
    @Override
    public SalesTop10ReportVO getSalesTop10(LocalDate begin, LocalDate end) {
        List<GoodsSalesDTO> salesTop10 = orderMapper.getSalesTop10(
                begin.atStartOfDay(), end.plusDays(1).atStartOfDay(), Orders.COMPLETED);
        List<String> names = salesTop10.stream().map(GoodsSalesDTO::getName).collect(Collectors.toList());
        List<Integer> numbers = salesTop10.stream().map(GoodsSalesDTO::getNumber).collect(Collectors.toList());

        return SalesTop10ReportVO.builder()
                .nameList(StringUtils.join(names, ","))
                .numberList(StringUtils.join(numbers, ","))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] exportBusinessData() throws IOException {
        LocalDate today = LocalDate.now();
        LocalDate begin = today.minusDays(30);
        ClassPathResource template = new ClassPathResource("template/运营数据报表模板.xlsx");
        try (InputStream input = template.getInputStream();
             XSSFWorkbook workbook = new XSSFWorkbook(input);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.getSheetAt(0);
            sheet.getRow(1).getCell(1).setCellValue("时间：" + begin + " 至 " + today.minusDays(1));

            // 区间完成率和客单价按整个周期计算
            BusinessDataVO total = workspaceService.getBusinessData(begin.atStartOfDay(), today.atStartOfDay());
            Row overview = sheet.getRow(3);
            overview.getCell(2).setCellValue(total.getTurnover());
            overview.getCell(4).setCellValue(total.getOrderCompletionRate());
            overview.getCell(6).setCellValue(total.getNewUsers());
            sheet.getRow(4).getCell(2).setCellValue(total.getValidOrderCount());
            sheet.getRow(4).getCell(4).setCellValue(total.getUnitPrice());

            // 模板第8行开始为每日明细
            int rowIndex = 7;
            for (LocalDate date = begin; date.isBefore(today); date = date.plusDays(1)) {
                BusinessDataVO daily = workspaceService.getBusinessData(
                        date.atStartOfDay(), date.plusDays(1).atStartOfDay());
                Row row = sheet.getRow(rowIndex++);
                row.getCell(1).setCellValue(date.toString());
                row.getCell(2).setCellValue(daily.getTurnover());
                row.getCell(3).setCellValue(daily.getValidOrderCount());
                row.getCell(4).setCellValue(daily.getOrderCompletionRate());
                row.getCell(5).setCellValue(daily.getUnitPrice());
                row.getCell(6).setCellValue(daily.getNewUsers());
            }
            workbook.write(output);
            return output.toByteArray();
        }
    }
}
