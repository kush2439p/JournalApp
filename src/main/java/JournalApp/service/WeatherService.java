package JournalApp.service;

import JournalApp.api.response.WeatherResponse;
import JournalApp.cache.AppCache;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class WeatherService {
    @Value("${weather.api.key}")
    private String apiKey;

    @Autowired
    private AppCache appCache;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private RedisService redisService;

    public WeatherResponse getWeather(String city){

       WeatherResponse weatherResponse = redisService.get("whether_of_" + city,WeatherResponse.class);
       if(weatherResponse!= null){
           return weatherResponse;
       }else{
           String finalAPI = appCache.appCache.get("weather_api").replace("<city>",city).replace("<apiKey>",apiKey);
           ResponseEntity<WeatherResponse> response = restTemplate.exchange(finalAPI, HttpMethod.GET,null,WeatherResponse.class);
           WeatherResponse body = response.getBody();
           if(body!= null){
               redisService.set("weather_of_" + city,body,300l);
           }
           return body;
       }

        //in case if we want to send post request although which isn't applicable to this api but if we want
        //to then we can say HttpMethod.POST , now with this post request we need to send our body but
        //that goes with json and heder as well so what to do ? no worries spring boot got you .

//        HttpHeaders httpHeaders= new HttpHeaders();
//        httpHeaders.set("key","value");//setting header means key and it's value
//        User user = User.builder().userName("Vipul").password("Vipul").build();//building an entity to send
//        //user and password for authentication not really user and password but we can send te information we
//        //wanna post this is just to show how? and then we create an http entitys list of users attached with
//        //header and send in requestEntity section where we are sharing null currently .
//        HttpEntity<User>httpEntity = new HttpEntity<>(user,httpHeaders);


    }
}
