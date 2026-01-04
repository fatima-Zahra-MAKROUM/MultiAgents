import jade.core.Agent;
import jade.core.AID;
import jade.core.behaviours.*;
import jade.lang.acl.ACLMessage;
import jade.lang.acl.MessageTemplate;
import jade.domain.DFService;
import jade.domain.FIPAException;
import jade.domain.FIPAAgentManagement.DFAgentDescription;
import jade.domain.FIPAAgentManagement.ServiceDescription;
import javax.swing.*;
import java.awt.*;
import java.util.*;

public class AuctioneerAgent extends Agent {
    private AuctioneerGUI gui;
    private String currentArticle;
    private double minimumPrice;
    private Map<AID, Double> proposals;
    private AID sellerAID;
    private boolean multiRound = false;
    private int currentRound = 1;
    private int maxRounds = 3;
    
    protected void setup() {
        System.out.println("Agent Commissaire-Priseur " + getAID().getName() + " est prêt.");
        
        DFAgentDescription dfd = new DFAgentDescription();
        dfd.setName(getAID());
        ServiceDescription sd = new ServiceDescription();
        sd.setType("auction");
        sd.setName("auction-service");
        dfd.addServices(sd);
        
        try {
            DFService.register(this, dfd);
        } catch (FIPAException fe) {
            fe.printStackTrace();
        }
        
        gui = new AuctioneerGUI(this);
        gui.setVisible(true);
        
        addBehaviour(new ReceiveRequestBehaviour());
    }
    
    public void setMultiRound(boolean multi, int rounds) {
        this.multiRound = multi;
        this.maxRounds = rounds;
    }
    
    private class ReceiveRequestBehaviour extends CyclicBehaviour {
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchConversationId("auction-request");
            ACLMessage msg = receive(mt);
            
            if (msg != null) {
                sellerAID = msg.getSender();
                String content = msg.getContent();
                String[] parts = content.split(";");
                currentArticle = parts[0];
                minimumPrice = Double.parseDouble(parts[1]);
                proposals = new HashMap<>();
                currentRound = 1;
                
                gui.displayMessage("Nouvelle enchère reçue: " + currentArticle + 
                                 " (Prix minimum: " + minimumPrice + " DH)");
                
                myAgent.addBehaviour(new CallForProposalsBehaviour());
            } else {
                block();
            }
        }
    }
    
    private class CallForProposalsBehaviour extends OneShotBehaviour {
        public void action() {
            DFAgentDescription template = new DFAgentDescription();
            ServiceDescription sd = new ServiceDescription();
            sd.setType("buyer");
            template.addServices(sd);
            
            try {
                DFAgentDescription[] result = DFService.search(myAgent, template);
                
                gui.displayMessage("\n=== TOUR " + currentRound + " ===");
                gui.displayMessage("Envoi de CFP à " + result.length + " acheteurs...");
                
                ACLMessage cfp = new ACLMessage(ACLMessage.CFP);
                for (DFAgentDescription dfad : result) {
                    cfp.addReceiver(dfad.getName());
                }
                
                String cfpContent = currentArticle + ";" + minimumPrice;
                if (multiRound) {
                    double bestPrice = proposals.values().stream()
                        .max(Double::compare).orElse(minimumPrice);
                    cfpContent += ";" + bestPrice + ";" + currentRound;
                }
                
                cfp.setContent(cfpContent);
                cfp.setConversationId("auction-cfp");
                cfp.setReplyWith("cfp" + System.currentTimeMillis());
                send(cfp);
                
                myAgent.addBehaviour(new ReceiveProposalsBehaviour(result.length));
                
            } catch (FIPAException fe) {
                fe.printStackTrace();
            }
        }
    }
    
    private class ReceiveProposalsBehaviour extends Behaviour {
        private int expectedReplies;
        private int repliesReceived = 0;
        private long deadline;
        
        public ReceiveProposalsBehaviour(int expected) {
            this.expectedReplies = expected;
            this.deadline = System.currentTimeMillis() + 10000; // 10 secondes
        }
        
        public void action() {
            MessageTemplate mt = MessageTemplate.MatchConversationId("auction-proposal");
            ACLMessage msg = receive(mt);
            
            if (msg != null) {
                repliesReceived++;
                
                if (msg.getPerformative() == ACLMessage.PROPOSE) {
                    double proposedPrice = Double.parseDouble(msg.getContent());
                    proposals.put(msg.getSender(), proposedPrice);
                    gui.displayMessage("Proposition reçue de " + msg.getSender().getLocalName() + 
                                     ": " + proposedPrice + " DH");
                } else {
                    gui.displayMessage(msg.getSender().getLocalName() + " refuse de participer.");
                }
            } else {
                block();
            }
        }
        
        public boolean done() {
            boolean allReceived = repliesReceived >= expectedReplies;
            boolean timeout = System.currentTimeMillis() > deadline;
            
            if (allReceived || timeout) {
                if (multiRound && currentRound < maxRounds && proposals.size() > 1) {
                    currentRound++;
                    myAgent.addBehaviour(new CallForProposalsBehaviour());
                } else {
                    myAgent.addBehaviour(new ChooseWinnerBehaviour());
                }
                return true;
            }
            return false;
        }
    }
    
    private class ChooseWinnerBehaviour extends OneShotBehaviour {
        public void action() {
            if (proposals.isEmpty()) {
                gui.displayMessage("\nAucune proposition reçue!");
                
                ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
                inform.addReceiver(sellerAID);
                inform.setContent("Aucune proposition reçue");
                inform.setConversationId("auction-result");
                send(inform);
                return;
            }
            
            AID winner = null;
            double bestPrice = 0;
            
            for (Map.Entry<AID, Double> entry : proposals.entrySet()) {
                if (entry.getValue() > bestPrice) {
                    bestPrice = entry.getValue();
                    winner = entry.getKey();
                }
            }
            
            gui.displayMessage("\n=== RÉSULTAT FINAL ===");
            gui.displayMessage("Gagnant: " + winner.getLocalName());
            gui.displayMessage("Prix: " + bestPrice + " DH");
            
            ACLMessage accept = new ACLMessage(ACLMessage.ACCEPT_PROPOSAL);
            accept.addReceiver(winner);
            accept.setContent("Félicitations! Vous avez gagné pour " + bestPrice + " DH");
            accept.setConversationId("auction-result");
            send(accept);
            
            for (AID buyer : proposals.keySet()) {
                if (!buyer.equals(winner)) {
                    ACLMessage reject = new ACLMessage(ACLMessage.REJECT_PROPOSAL);
                    reject.addReceiver(buyer);
                    reject.setContent("Désolé, vous n'avez pas gagné.");
                    reject.setConversationId("auction-result");
                    send(reject);
                }
            }
            
            ACLMessage inform = new ACLMessage(ACLMessage.INFORM);
            inform.addReceiver(sellerAID);
            inform.setContent("Article vendu à " + winner.getLocalName() + 
                            " pour " + bestPrice + " DH");
            inform.setConversationId("auction-result");
            send(inform);
        }
    }
    
    protected void takeDown() {
        try {
            DFService.deregister(this);
        } catch (FIPAException fe) {
            fe.printStackTrace();
        }
        
        if (gui != null) {
            gui.dispose();
        }
        System.out.println("Agent Commissaire-Priseur " + getAID().getName() + " se termine.");
    }
}

class AuctioneerGUI extends JFrame {
    private AuctioneerAgent agent;
    private JTextArea messageArea;
    private JCheckBox multiRoundCheck;
    private JSpinner roundsSpinner;
    
    public AuctioneerGUI(AuctioneerAgent a) {
        super("Agent Commissaire-Priseur");
        agent = a;
        
        setLayout(new BorderLayout());
        
        JPanel configPanel = new JPanel(new FlowLayout());
        configPanel.setBorder(BorderFactory.createTitledBorder("Configuration"));
        
        multiRoundCheck = new JCheckBox("Enchères multi-tours");
        configPanel.add(multiRoundCheck);
        
        configPanel.add(new JLabel("Nombre de tours:"));
        roundsSpinner = new JSpinner(new SpinnerNumberModel(3, 2, 10, 1));
        configPanel.add(roundsSpinner);
        
        JButton applyButton = new JButton("Appliquer");
        applyButton.addActionListener(e -> {
            boolean multi = multiRoundCheck.isSelected();
            int rounds = (Integer) roundsSpinner.getValue();
            agent.setMultiRound(multi, rounds);
            displayMessage("Configuration: " + (multi ? "Multi-tours (" + rounds + ")" : "Tour unique"));
        });
        configPanel.add(applyButton);
        
        add(configPanel, BorderLayout.NORTH);
        
        messageArea = new JTextArea(20, 50);
        messageArea.setEditable(false);
        messageArea.setFont(new Font("Monospaced", Font.PLAIN, 12));
        JScrollPane scrollPane = new JScrollPane(messageArea);
        scrollPane.setBorder(BorderFactory.createTitledBorder("Activités de l'enchère"));
        add(scrollPane, BorderLayout.CENTER);
        
        setSize(650, 500);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    }
    
    public void displayMessage(String message) {
        messageArea.append(message + "\n");
        messageArea.setCaretPosition(messageArea.getDocument().getLength());
    }
}