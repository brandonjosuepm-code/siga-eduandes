FROM eclipse-temurin:21-jdk-alpine
WORKDIR /app
COPY SigaEduAndesApp.java .
RUN javac SigaEduAndesApp.java
EXPOSE 8080
CMD ["java", "SigaEduAndesApp"]
