//package JournalApp.Service;
//
//import JournalApp.repository.UserRepository;
//import org.assertj.core.util.Strings;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Disabled;
//import org.junit.jupiter.api.Test;
//import org.junit.jupiter.params.ParameterizedTest;
//import org.junit.jupiter.params.provider.CsvSource;
//import org.junit.jupiter.params.provider.ValueSource;
//import org.springframework.beans.factory.annotation.Autowired;
//import org.springframework.boot.test.context.SpringBootTest;
//
//import static org.junit.jupiter.api.Assertions.assertEquals;
//import static org.junit.jupiter.api.Assertions.assertNotNull;
//@Disabled
//@SpringBootTest
//public class UserServiceTests {
//
//
////    @BeforeEach//used when you want to initialie some value bfore running some test
//    //there is @AfterAll and BeforeAll as well
//
//    @Autowired
//     private UserRepository userRepository;
//    @Disabled
//    @Test
//    public void testAdd(){
//        assertEquals(4,2+2);
//        assertNotNull(userRepository.findByUserName("ram"));
//    }
//    @ParameterizedTest
//    @ValueSource(strings = {
//            "ram",
//            "shyam",
//            "vipul"
//    })
//    public void testFindByUserName(String name){
//        assertNotNull(userRepository.findByUserName(name));
//    }
//    @Disabled
//    @ParameterizedTest
//    @CsvSource({
//            "1,1,2",
//            "2,10,12",
//            "3,3,9"
//    })
//    public void test(int a,int b,int expected){
//        assertEquals(expected,a+b);
//    }
//
//}
