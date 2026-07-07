# JournalApp — Complete Project Guide

A Spring Boot journaling application where users can sign up, log in with JWT-based authentication, write journal entries, and get weekly sentiment summary emails. Uses MongoDB for storage, Redis for caching, and a custom JWT filter for security.

This README is written so that when you come back to this project after a break, you can re-read it and remember **why** things are built the way they are — not just what the code does.

---

## Table of Contents
1. [Core Concepts You Should Know](#core-concepts-you-should-know)
2. [Project Workflow](#project-workflow)
3. [Redis in This Project](#redis-in-this-project)
4. [Spring Security — Full Flow](#spring-security--full-flow)
5. [Things That Can Be Improved](#things-that-can-be-improved)

---

## Core Concepts You Should Know

### 1. What is ApplicationContext?

Think of `ApplicationContext` as a big container that Spring creates when your app starts. Its job is to:

- Read all your classes marked with `@Component`, `@Service`, `@Repository`, `@Controller`, `@Configuration`, etc.
- Create objects (called **beans**) out of them.
- Wire them together automatically wherever you write `@Autowired`.
- Keep all these objects alive for the whole life of the application (unless you tell it otherwise).

So when you see this in `SpringSecurity.java`:

```java
@Autowired
private UserDetailsServiceImpl userDetailsService;
```

You never wrote `new UserDetailsServiceImpl()` anywhere. The `ApplicationContext` created that object once (because it's marked `@Service`), stored it inside itself, and handed it to you wherever it's needed. That's called **Dependency Injection** — you don't create your dependencies, the container gives them to you.

In your project, examples of things living inside the `ApplicationContext`:
- `RedisTemplate` bean (from `RedisConfig`)
- `AuthenticationManager`, `PasswordEncoder` (from `SpringSecurity`)
- `JwtFilter`, `JwtUtil`, `AppCache` (auto-detected via `@Component`)
- All your `@Service` and `@Repository` classes

When `JournalApplication.main()` runs `SpringApplication.run(...)`, this is the exact moment the `ApplicationContext` gets built, scans your whole `JournalApp` package, and starts wiring everything.

---

### 2. Serialization and Deserialization

- **Serialization** = converting a Java object into a format that can travel or be stored (usually a String, like JSON, or raw bytes).
- **Deserialization** = the reverse — taking that JSON/bytes and turning it back into a Java object.

You already use this in **three different places** in your project, and it's worth noticing how differently each one does it:

**a) JWT tokens (`JwtUtil.java`)**
A JWT is not really "serialized Java object" — it's a signed piece of text made of three Base64 parts: header, payload (claims), and signature. When you write:
```java
Jwts.builder().claims(claims).subject(subject)...signWith(getSigningKey()).compact();
```
you are serializing a `Map<String, Object>` of claims into a compact token string. When `JwtFilter` reads it back with `extractAllClaims()`, that's deserialization.

**b) Redis caching (`RedisService.java`)**
Here you manually serialize using Jackson's `ObjectMapper`:
```java
String jsonValue = objectMapper.writeValueAsString(o);   // serialize: Object -> JSON String
redisTemplate.opsForValue().set(key, jsonValue, ttl, TimeUnit.SECONDS);
```
and deserialize when reading:
```java
Object o = redisTemplate.opsForValue().get(key);
return mapper.readValue(o.toString(), entityClass);       // deserialize: JSON String -> Object
```
Notice: your `RedisConfig` sets `StringRedisSerializer` for both key and value — meaning Redis itself just stores plain strings. The actual object-to-JSON conversion is being done manually inside `RedisService`, not by Spring Data Redis's automatic serializers. This works, but it's an extra manual step you're doing yourself (more on this in the "improvements" section).

**c) MongoDB documents**
Every time you save a `User` or `JournalEntry` object with `userRepository.save(user)`, Spring Data MongoDB serializes your Java object into a BSON document (Mongo's binary JSON format) automatically, using your `@Document`, `@Id`, `@Indexed` annotations as instructions. When you fetch it back, it deserializes BSON into your Java object automatically. You don't write any manual code for this — it's all handled behind the scenes by `MongoTemplate`.

---

### 3. MongoDB vs MySQL, and JPA usage difference

Your project **only uses MongoDB** — there's no MySQL/JPA code here at all (no `@Entity`, no `JpaRepository`, no SQL). But since you want to remember the difference for future projects, here it is:

| | MongoDB | MySQL |
|---|---|---|
| Data model | Documents (JSON/BSON-like) | Tables with rows and columns |
| Schema | Flexible — one document can have fields another doesn't | Fixed schema — every row must match the table structure |
| Relationships | Usually embedded or referenced (`@DBRef`) | Foreign keys, joins |
| Query language | Its own query API / Mongo Query Language | SQL |
| Spring abstraction | `MongoRepository` | `JpaRepository` |

**How your repositories look (MongoDB style):**
```java
public interface UserRepository extends MongoRepository<User, ObjectId> {
    User findByUserName(String username);
}
```
`MongoRepository<User, ObjectId>` means: this repository manages `User` documents, and their ID type is `ObjectId` (Mongo's native ID type — a 12-byte identifier, not an auto-increment integer).

**If this same repository was written for MySQL with JPA, it would look like:**
```java
public interface UserRepository extends JpaRepository<User, Long> {
    User findByUserName(String username);
}
```
Same method name, same idea (Spring auto-generates the query from the method name in both cases) — but:
- The entity would need `@Entity` and `@Table` instead of `@Document`.
- The ID would typically be `Long` with `@GeneratedValue(strategy = GenerationType.IDENTITY)` instead of Mongo's `ObjectId`.
- Relationships (like a User having many JournalEntries) would use `@OneToMany`/`@ManyToOne` with actual foreign keys, instead of your current `@DBRef` approach.
- Under the hood, JPA translates your method calls into actual SQL statements (`SELECT * FROM users WHERE user_name = ?`), while Spring Data MongoDB translates them into Mongo query documents.

**Your `User` entity uses `@DBRef`:**
```java
@DBRef
private List<JournalEntry> journalEntries = new ArrayList<>();
```
This is Mongo's way of saying "this field is a reference to documents in another collection" (similar spirit to a foreign key, but Mongo has no real joins — Spring Data MongoDB does a separate query behind the scenes to fetch these referenced documents).

---

## Project Workflow

Here's the actual flow of your app, end-to-end, using your real class names.

### A. Signup
```
POST /journal/public/signup  →  PublicController.createUser()
  → UserService.saveNewUser(user)
      - encodes password with BCryptPasswordEncoder
      - sets default role "USER"
      - userRepository.save(user)  → stored in MongoDB "users" collection
```

### B. Login
```
POST /journal/public/login  →  PublicController.login()
  → authenticationManager.authenticate(username, password)
      - internally calls DaoAuthenticationProvider
      - which calls UserDetailsServiceImpl.loadUserByUsername()
      - which calls userRepository.findByUserName()
      - password is checked against BCrypt hash
  → jwtUtil.generateToken(username)
  → JWT string returned to client
```
Client stores this JWT (usually in local storage or a mobile secure store) and sends it on every future request as:
```
Authorization: Bearer <token>
```

### C. Every authenticated request (e.g. creating a journal entry)
```
Request comes in with Authorization header
  → JwtFilter.doFilterInternal() runs BEFORE the controller
      - extracts username from token (jwtUtil.extractUsername)
      - loads UserDetails again from DB
      - validates token isn't expired
      - manually sets Authentication into SecurityContextHolder
  → SecurityFilterChain checks the URL rules (authorizeHttpRequests)
  → if allowed, request reaches JournalEntryControllerV2
      - reads the username from SecurityContextHolder (not from request body!)
      - calls JournalEntryService.saveEntry(entry, username)
          - fetches User, attaches new entry, saves both User and JournalEntry
```

### D. Weather feature (used in the greeting endpoint)
```
GET /journal/user  → UserController.greeting()
  → WeatherService.getWeather("Ujjain")
      - first checks Redis cache (RedisService.get)
      - if cache miss: builds URL from AppCache (loaded from MongoDB config collection)
      - calls external weather API via RestTemplate
      - stores result in Redis with 300 second TTL
```

### E. Background jobs (`UserScheduler`)
- Every Sunday 9 AM: goes through users who opted into `sentimentAnalysis`, looks at their last 7 days of journal entries, finds their most common mood, and emails them a summary.
- Every hour: reloads `AppCache` from MongoDB (so if you update a config value in the DB, like the weather API URL template, it refreshes without restarting the app).

### High-level architecture

```
Client
  │  Authorization: Bearer <JWT>
  ▼
JwtFilter (checks token, sets SecurityContext)
  ▼
SecurityFilterChain (checks URL access rules)
  ▼
Controllers (PublicController / UserController / JournalEntryControllerV2 / AdminController)
  ▼
Services (UserService / JournalEntryService / WeatherService / EmailService / RedisService)
  ▼
Repositories (UserRepository / JournalEntryRepository / ConfigJournalAppRepository)
  ▼
MongoDB Atlas                    Redis Cloud (cache)                Gmail SMTP (emails)
```

---

## Redis in This Project

### What Redis actually is
Redis is an **in-memory key-value store**. Unlike MongoDB (which writes to disk and is meant for permanent storage), Redis keeps data in RAM, which makes reading and writing extremely fast — but data is usually temporary (you set an expiry, called **TTL — Time To Live**).

### Why you're using it here
Calling an external weather API on every single request is slow and wasteful — the weather for a city doesn't change every second. So the pattern used here is called **cache-aside** (also called lazy loading):

1. Check the cache first.
2. If data is there (**cache hit**) → return it immediately, skip the external API entirely.
3. If not there (**cache miss**) → fetch from the real source (weather API), then **save it into the cache** for next time, then return it.

### How it's wired in your code

**`RedisConfig.java`** — sets up the connection:
```java
@Bean
public RedisTemplate redisTemplte(RedisConnectionFactory factory){
    RedisTemplate redisTemplate = new RedisTemplate<>();
    redisTemplate.setConnectionFactory(factory);
    redisTemplate.setKeySerializer(new StringRedisSerializer());
    redisTemplate.setValueSerializer(new StringRedisSerializer());
    return redisTemplate;
}
```
- `RedisConnectionFactory` is auto-configured by Spring Boot from your `application-dev.yml` (`REDIS_HOST`, `REDIS_PORT`, `REDIS_PASSWORD`).
- `StringRedisSerializer` on both key and value means: whatever you store, Redis will keep it as a plain string. This is why `RedisService` has to manually convert objects to JSON text before storing them — Redis itself isn't doing any object conversion, it just stores/returns strings.

**`RedisService.java`** — the generic get/set wrapper:
```java
public void set(String key, Object o, Long ttl){
    String jsonValue = objectMapper.writeValueAsString(o);   // Object → JSON string
    redisTemplate.opsForValue().set(key, jsonValue, ttl, TimeUnit.SECONDS);
}

public <T> T get(String key, Class<T> entityClass){
    Object o = redisTemplate.opsForValue().get(key);
    return mapper.readValue(o.toString(), entityClass);      // JSON string → Object
}
```
This is a reusable helper — any service can cache any object type by passing the target class.

**`WeatherService.java`** — actually using it:
```java
WeatherResponse weatherResponse = redisService.get("whether_of_" + city, WeatherResponse.class);
if (weatherResponse != null) {
    return weatherResponse;                          // cache hit, no external API call
} else {
    // call real weather API
    redisService.set("weather_of_" + city, body, 300L);   // cache for 300 seconds (5 minutes)
    return body;
}
```

### The rdcli connection you set up
Since your Redis instance is a remote cloud Redis (Redis Cloud, based on the host `*.db.redis.io`), and you're on Windows without WSL, `rdcli` is what lets you open a CLI connection to inspect keys directly (`GET weather_of_Ujjain`, `TTL weather_of_Ujjain`, etc.) without needing native Redis tools built for Linux.

### Key things to remember about Redis in general
- It's not a replacement for MongoDB — it's a **speed layer in front of** slow/expensive operations (external APIs, heavy DB queries).
- TTL is what keeps it from growing forever — after the time passes, the key just disappears.
- Because everything lives in RAM, if the Redis server restarts, cached data is gone — but that's fine here, since it will just be re-fetched from the weather API on the next request (cache-aside self-heals).

---

## Spring Security — Full Flow

### The building blocks

**1. `SecurityFilterChain` (in `SpringSecurity.java`)**
This is the master rule book for every incoming HTTP request:
```java
.authorizeHttpRequests(request -> request
    .requestMatchers("/public/**").permitAll()
    .requestMatchers("/journal/**","/user/**").authenticated()
    .requestMatchers("/admin/**").hasRole("ADMIN")
    .anyRequest().authenticated())
.csrf(AbstractHttpConfigurer::disable)
.addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
```
- `/public/**` (signup, login) → anyone can access, no token needed.
- `/journal/**`, `/user/**` → must be logged in (valid JWT).
- `/admin/**` → must be logged in **and** have the `ADMIN` role.
- CSRF protection is disabled — this is normal for token-based APIs (CSRF matters for cookie-based sessions where the browser sends cookies automatically; since JWT is sent manually via header, CSRF attacks don't apply the same way).
- `addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)` — this is the important line. It tells Spring Security: "before you even try your normal login-form-based filter, run my custom `JwtFilter` first."

**2. `JwtFilter.java`** — runs on every single request
```java
String authorizationHeader = request.getHeader("Authorization");
if (authorizationHeader != null && authorizationHeader.startsWith("Bearer ")) {
    jwt = authorizationHeader.substring(7);
    username = jwtUtil.extractUsername(jwt);
}
if (username != null) {
    UserDetails userDetails = userDetailsService.loadUserByUsername(username);
    if (jwtUtil.validateToken(jwt)) {
        UsernamePasswordAuthenticationToken auth =
            new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
chain.doFilter(request, response);
```
Step by step:
1. Look for the `Authorization: Bearer <token>` header.
2. Pull the token out, extract the username from it (no DB call needed here — the username is inside the token itself, `JwtUtil.extractUsername` just decodes the claims).
3. Load the full `UserDetails` from the database (needed to get roles/authorities, since the token itself doesn't carry the full user object).
4. Validate the token isn't expired.
5. If everything checks out, manually build an `Authentication` object and put it into `SecurityContextHolder` — this is what makes `SecurityContextHolder.getContext().getAuthentication()` work later inside your controllers.
6. Whether or not a token was found/valid, `chain.doFilter()` is always called — this passes the request further down the filter chain. If no valid authentication was set, the request will simply be rejected later by the `authorizeHttpRequests` rules (for protected routes) — unless it's a `/public/**` route, which doesn't need authentication anyway.

**3. `AuthenticationManager` + `DaoAuthenticationProvider`** — only used at login time
```java
@Bean
public AuthenticationManager authenticationManager() {
    DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
    provider.setUserDetailsService(userDetailsService);
    provider.setPasswordEncoder(passwordEncoder());
    return new ProviderManager(provider);
}
```
This bean is **only used once**, inside `PublicController.login()`. It's what actually checks "does this raw password match the BCrypt hash stored in the DB." Every request *after* login uses `JwtFilter` instead — the `AuthenticationManager` is not involved again until the user logs in again (or the token expires and they need a new one).

**4. `UserDetailsServiceImpl`** — the bridge between Spring Security and your MongoDB
```java
public UserDetails loadUserByUsername(String username) {
    User user = userRepository.findByUserName(username);
    return org.springframework.security.core.userdetails.User.builder()
            .username(user.getUserName())
            .password(user.getPassword())
            .roles(user.getRoles().toArray(new String[0]))
            .build();
}
```
Spring Security doesn't know about your `User` entity at all — it only understands its own internal `UserDetails` interface. This class's whole job is to translate your MongoDB `User` document into something Spring Security can understand (username, password hash, roles).

### Full request-by-request picture

**Login request:**
```
POST /journal/public/login {username, password}
  → matches /public/** → permitAll, JwtFilter runs but finds no Authorization header, does nothing
  → reaches PublicController.login()
  → AuthenticationManager → DaoAuthenticationProvider → UserDetailsServiceImpl → checks BCrypt hash
  → if correct: JwtUtil.generateToken() → JWT sent back to client
```

**Any protected request afterward:**
```
GET /journal/user  (Authorization: Bearer <jwt>)
  → JwtFilter extracts username from token, validates it, loads UserDetails, sets SecurityContext
  → authorizeHttpRequests sees /user/** needs "authenticated" → SecurityContext has a valid Authentication → allowed
  → reaches UserController, which reads the username back out via SecurityContextHolder
```

**Admin-only request:**
```
GET /journal/admin/all-users  (Authorization: Bearer <jwt of a non-admin user>)
  → JwtFilter sets Authentication with roles ["USER"] only
  → authorizeHttpRequests requires role ADMIN for /admin/**
  → user has no ADMIN role → 403 Forbidden, never reaches AdminController
```

### Why JWT instead of sessions here
Since this is a stateless REST API (no server-side session store for login state), JWT fits naturally — the server never has to "remember" who's logged in between requests. Each request proves itself with a signed token. This is also why `RedisTemplate` here is used for weather caching, not for session storage (some apps use Redis to store sessions — this project doesn't do that, it uses Redis purely as an API response cache).

---

## Things That Can Be Improved

A few honest observations from reading through the code — useful to revisit when you have time:

1. **Hardcoded JWT secret key** — `JwtUtil.SECRET_KEY` is hardcoded in the source file. This should come from an environment variable, same way you moved your Redis/Mongo credentials out. If this key leaks, anyone can forge valid tokens for any user.

2. **Misleading comment on token expiry** — the code comment says `// 5 minutes expiration time` but the actual value is `1000 * 60 * 50`, which is 50 minutes, not 5. Worth fixing the comment so future-you isn't confused.

3. **No token expiry check beyond "not expired"** — there's no refresh token mechanism. Once a token expires, the user must log in again from scratch. For a smoother experience, a refresh-token flow (short-lived access token + longer-lived refresh token) is a common upgrade — and this is a natural place to use Redis (store refresh tokens with TTL, and support logout by deleting them).

4. **No real logout endpoint** — since JWT is stateless, there's currently no way to invalidate a token before it naturally expires (e.g. if a user's device is stolen). A common fix: maintain a Redis-based token blacklist — on logout, store the token (or its ID) in Redis with a TTL equal to its remaining lifetime; `JwtFilter` checks this blacklist before trusting a token.

5. **`RedisTemplate` and `RedisConfig` use raw types** — `RedisTemplate redisTemplate = new RedisTemplate<>();` (raw `RedisTemplate` instead of `RedisTemplate<String, String>` or similar) causes unchecked-type warnings. Adding proper generics would be cleaner and safer.

6. **`RedisService.get()` will throw a `NullPointerException`** if the key doesn't exist — `redisTemplate.opsForValue().get(key)` returns `null` on a cache miss, and the very next line calls `o.toString()` without checking for `null` first. Right now this is silently caught by the surrounding try/catch and just returns `null`, but it's relying on exception-handling instead of an explicit null check, which hides the real reason for failure in logs.

7. **Small inconsistent naming** — in `WeatherService`, the cache **read** key uses `"whether_of_" + city` (typo: "whether" instead of "weather") while the cache **write** key uses `"weather_of_" + city`. Because these two strings don't match, **the cache is never actually hit** — every single call currently re-fetches from the external API, silently defeating the whole purpose of caching! This is worth fixing — it's a one-character bug with a real performance impact.

8. **Duplicate/dead code left in comments** — `WeatherService` has a large commented-out block about POST requests that isn't used; `JournalEntryService` has a commented method stub. Fine for personal learning notes, but worth cleaning up before treating this as a portfolio-ready project.

9. **Secrets still present in `application-prod.yml` and `application.properties`** — these two files still contain your real MongoDB URI and password in plain text (only `application-dev.yml` was cleaned up earlier). These need the same `${MONGO_URI}` treatment, and the exposed password should be rotated in MongoDB Atlas.

10. **Password update endpoint stores plain text if not re-encoded** — in `UserController.updateUser()`, the new password from the request body is saved directly (`userInDb.setPassword(user.getPassword())`) without passing it through `PasswordEncoder.encode()` first. This means updating your password through this endpoint would break login afterward (since the stored value is no longer a BCrypt hash) or, worse, store your real password in the DB unencoded.

11. **Login endpoint returns the same generic error for both "user doesn't exist" and "wrong password"** — this is actually good security practice (don't reveal which one failed to an attacker), just noting it's intentional-looking and worth keeping that way rather than "fixing" it to be more specific.

None of these are urgent — the project works and demonstrates solid understanding of Spring Security + JWT + Redis + MongoDB together. These are the kind of refinements that turn a working student project into an interview-ready one.
