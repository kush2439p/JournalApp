//package JournalApp.Service;
//
//import JournalApp.repository.UserRepository;
//import JournalApp.service.UserDetailsServiceImpl;
//import org.junit.jupiter.api.Assertions;
//import org.junit.jupiter.api.BeforeEach;
//import org.junit.jupiter.api.Test;
//import org.mockito.ArgumentMatchers;
//import org.mockito.Mock;
//import org.mockito.MockitoAnnotations;
//import org.springframework.beans.factory.annotation.Autowired;
//import JournalApp.entity.User; // Adjust the package path to match your project structure
//import org.springframework.boot.test.context.SpringBootTest;
//import org.springframework.security.core.userdetails.UserDetails;
//import org.springframework.test.context.bean.override.mockito.MockitoBean;
//
//import java.util.ArrayList;
//
//import static org.mockito.Mockito.*;
//
//@SpringBootTest
//public class UserDetailsServiceImplTests {
//    @Autowired
////    private UserDetailsServiceImpl userDetailsService;
//
//    @MockitoBean
//    private UserRepository userRepository;
//
////    @BeforeEach
////    void setUp(){
////        MockitoAnnotations.initMocks(this);
////    }
//
//    @Test
//    void loadUserByUsernameTest(){
//        when(userRepository.findByUserName("ram")).thenReturn(User.builder().userName("ram").password("ram").roles(new ArrayList<>()).build());
//        UserDetails user = userDetailsService.loadUserByUsername("ram");
//        Assertions.assertNotNull(user);
//    }
//}
