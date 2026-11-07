package com.sky.controller.admin;

import com.sky.result.Result;
import com.sky.utils.AliOssUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.UUID;

@RequestMapping("/admin/common")
@RestController
public class CommonController {

    @Autowired
    private AliOssUtil aliOssUtil;

    /**
     * 文件上传
     * @param file
     * @return
     */
    @PostMapping("/upload")
    public Result<String> upload(MultipartFile file) {


        try{
            //获取原始文件名称
            String originalFilename =  file.getOriginalFilename();
            //获取文件属性
            String suffix = originalFilename.substring(originalFilename.lastIndexOf("."));
            //生成最后名称
            String name = UUID.randomUUID().toString().replace("-","")+suffix;
            //获取文件路径
            String filePath = aliOssUtil.upload(file.getBytes(), name);
            return Result.success(filePath);
        }catch(Exception exception)
        {
            exception.printStackTrace();
        }
        return null;
    }
}
