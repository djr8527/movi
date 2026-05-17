package ljl.bilibili.interceptor;

import cn.hutool.json.JSONUtil;
import javafx.scene.transform.Shear;
import ljl.bilibili.constant.AuthConstant;
import ljl.bilibili.enums.ResultCode;
import ljl.bilibili.util.Result;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

public class GatewayCheckInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {

        // String header = request.getHeader(AuthConstant.REQUEST_HEADER_GATEWAY_KEY);
        // if(header==null || !header.equals(AuthConstant.REQUEST_HEADER_GATEWAY_SECRET)){
        //     response.setContentType("application/json;charset=UTF-8");
        //     response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        //
        //     Result<Void> result = Result.error(ResultCode.FORBIDDEN, "非法访问：请通过网关请求 (Forbidden)");
        //     String jsonStr = JSONUtil.toJsonStr(result);
        //     response.getWriter().write(jsonStr);
        //     return false;
        // }

        return true;
    }
}
